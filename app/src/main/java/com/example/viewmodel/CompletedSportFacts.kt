package com.example.viewmodel

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.Normalizer
import java.util.Locale

import com.example.ui.components.TrainingMapGroup
import com.example.ui.components.TrainingMapSupport

/** Only positive completed evidence can support the consecutive-strength warning. */
internal enum class ReadinessStrength { CONFIRMED, SUPPLEMENTARY, UNKNOWN }

enum class CompletedSportKind {
    STRENGTH, RUN, TREADMILL, MOBILITY, CYCLING, WALK, CARDIO, OTHER;

    val isRun: Boolean get() = this == RUN || this == TREADMILL
}
data class CompletedSportFact(val date: LocalDate, val kind: CompletedSportKind, val minutes: Long?, val distanceKm: Double?,
    val startedAtMillis: Long? = null, val title: String? = null,
    val source: String? = null, val strengthConfirmedForReadiness: Boolean = false,
    val strengthUncertainForReadiness: Boolean = false)

/** A read-only projection of observed sessions, never targets, individual sets or unfulfilled plans. */
object CompletedSportFacts {
    fun rows(data: SportsData, workouts: List<WorkoutSession>, from: LocalDate, through: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): List<CompletedSportFact> =
        project(data, workouts, from, through, zone, now, includeReadinessEvidence = false)

    internal fun readinessRows(data: SportsData, workouts: List<WorkoutSession>, from: LocalDate, through: LocalDate,
        zone: ZoneId, now: Instant): List<CompletedSportFact> =
        project(data, workouts, from, through, zone, now, includeReadinessEvidence = true)

    private fun project(data: SportsData, workouts: List<WorkoutSession>, from: LocalDate, through: LocalDate,
        zone: ZoneId, now: Instant, includeReadinessEvidence: Boolean): List<CompletedSportFact> {
        if (from > through) return emptyList()
        val validHistory = data.history.filter {
            val start = parse(it.start)
            val end = parse(it.end)
            start != null && end != null && end > start && end <= now &&
                start.atZone(zone).toLocalDate() in from..through
        }
        val history = ActivityRecoverySupport.unique(validHistory)
        val strength = workouts.filter {
            it.started > 0 && it.ended >= it.started && it.entries.any { entry -> entry.done } &&
                Instant.ofEpochMilli(it.ended) <= now &&
                Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() in from..through
        }.distinctBy { it.id }

        // Prefer the local completed workout when a manually linked watch record represents it.
        val historyById = validHistory.associateBy { it.id }
        val usedRecords = mutableSetOf<String>()
        val pairedSessions = mutableSetOf<String>()
        val pairedRecords = mutableMapOf<String, SportSession>()
        strength.forEach { local ->
            val linked = (data.linkedWorkouts[local.id] ?: data.linkedActivities[local.plannedSessionId])?.let(historyById::get)
            if (linked != null && kind(linked) in setOf(CompletedSportKind.STRENGTH, CompletedSportKind.OTHER)) {
                val deduped = history.firstOrNull { record -> ActivityRecoverySupport.duplicate(record, linked) }
                if (deduped != null && usedRecords.add(deduped.id)) {
                    pairedSessions.add(local.id)
                    pairedRecords[local.id] = deduped
                }
            }
        }
        val availableStrengthRecords = history.filter { it.id !in usedRecords && kind(it) == CompletedSportKind.STRENGTH }
        val possiblePairs = strength.filterNot { it.id in pairedSessions }.associate { local ->
            val aStart = Instant.ofEpochMilli(local.started)
            val aEnd = Instant.ofEpochMilli(local.ended)
            local.id to availableStrengthRecords.filter { record ->
                val bStart = requireNotNull(parse(record.start))
                val bEnd = requireNotNull(parse(record.end))
                val overlap = Duration.between(maxOf(aStart, bStart), minOf(aEnd, bEnd)).seconds
                val longer = maxOf(Duration.between(aStart, aEnd).seconds, Duration.between(bStart, bEnd).seconds)
                longer > 0 && overlap * 1.0 / longer >= 0.8
            }
        }
        val occurrence = possiblePairs.values.flatten().groupingBy { it.id }.eachCount()
        possiblePairs.forEach { (id, matches) ->
            val record = matches.singleOrNull()
            if (record != null && occurrence[record.id] == 1) {
                usedRecords.add(record.id)
                pairedRecords[id] = record
            }
        }
        val importedRows = history.filterNot { it.id in usedRecords }.map { record ->
            val start = requireNotNull(parse(record.start)); val end = requireNotNull(parse(record.end))
            val sport = kind(record)
            val evidence = if (includeReadinessEvidence) watchStrengthEvidence(record, sport) else ReadinessStrength.UNKNOWN
            CompletedSportFact(start.atZone(zone).toLocalDate(), sport,
                Duration.between(start, end).toMinutes().takeIf { it > 0 },
                record.distanceKm?.takeIf { it.isFinite() && it > 0 && sport.isRun },
                start.toEpochMilli(), record.title.takeIf { it.isNotBlank() },
                if (includeReadinessEvidence) record.source.ifBlank { "zapis aktywności" } else null,
                evidence == ReadinessStrength.CONFIRMED,
                evidence == ReadinessStrength.SUPPLEMENTARY)
        }
        val localRows = strength.map {
            val linked = pairedRecords[it.id]
            val evidence = if (includeReadinessEvidence) localStrengthEvidence(it, linked) else ReadinessStrength.UNKNOWN
            CompletedSportFact(Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate(), CompletedSportKind.STRENGTH,
                (WorkoutSessionStore.activeDurationMillis(it) / 60_000L).takeIf { minutes -> minutes > 0 }, null,
                it.started, it.title.takeIf { title -> title.isNotBlank() },
                if (includeReadinessEvidence) "ukończona sesja FITMango" +
                (if (it.date != Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate().toString())
                    " (data planu: ${it.date})" else "") + (linked?.let { record ->
                    " + ${record.source.ifBlank { "zapis aktywności" }} (połączone)"
                } ?: "") else null, evidence == ReadinessStrength.CONFIRMED, evidence == ReadinessStrength.SUPPLEMENTARY)
        }
        return (importedRows + localRows).sortedBy { it.date }
    }

    // Do not change the global sport category used by history/achievements. Readiness needs
    // stronger evidence than a watch's generic calisthenics/workout label: a short abdominal
    // or mobility recording may be real activity without confirming a separate strength day.
    private fun normalized(value: String): String = Normalizer.normalize(
        value.lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").trim()

    private val CoreTitle = Regex("""\b(?:brzuch\w*|tulow\w*|core|abs|abdom\w*|plank|kalistenik\w*|calisthenic\w*)\b""")
    private val NonStrengthContext = Regex("""\b(?:pilates|stretch\w*|rozciag\w*|mobilnos\w*|mobility|yoga|joga|cardio|hiit|spacer|walk\w*|biezni\w*|treadmill|marsz\w*|bieg\w*|run(?:ning)?|rower\w*|cycling|warm[ -]?up|rozgrzewk\w*|cool[ -]?down|schlodzeni\w*)\b""")
    private val PostStrengthTitle = Regex("""\b(?:po\s+(?:treningu\s+)?silow\w*|after\s+(?:a\s+)?(?:strength|weight)\s*(?:training|workout)?|post[ -]+(?:strength|weightlifting))\b""")
    private val ClearStrengthTitle = Regex("""\b(?:silow[yaeo]\w*|strength|weightlifting|weight training|trening z ciezar\w*)\b""")
    // Only named split sessions (including the known home/gym qualifier), not a
    // split mentioned as context in a label such as "PULL — stretching".
    private val SplitTitle = Regex("""^(?:push|pull|legs|leg day|upper body|lower body)(?:\s*(?:day))?(?:\s*(?:[-–—:]\s*)?(?:dom|silownia|home|gym))?$""")
    private fun clearlyStrength(title: String) =
        !NonStrengthContext.containsMatchIn(title) && !PostStrengthTitle.containsMatchIn(title) &&
            (ClearStrengthTitle.containsMatchIn(title) || SplitTitle.matches(title))
    private fun watchStrengthEvidence(record: SportSession, sport: CompletedSportKind): ReadinessStrength {
        val key = SportSessionPresentation.typeKey(record.activityType)
        val name = normalized(record.title)
        val explicit = clearlyStrength(name)
        val supplementary = NonStrengthContext.containsMatchIn(name) || PostStrengthTitle.containsMatchIn(name) ||
            CoreTitle.containsMatchIn(name) && !explicit
        return when {
            // Explicit exercise type wins over vague title, but a named accessory session is
            // separate evidence: it is not treated as another confirmed full strength session.
            key in setOf("STRENGTH_TRAINING", "WEIGHTLIFTING") ->
                if (supplementary) ReadinessStrength.SUPPLEMENTARY else ReadinessStrength.CONFIRMED
            key == "CALISTHENICS" -> if (explicit && !supplementary) ReadinessStrength.CONFIRMED
                else ReadinessStrength.SUPPLEMENTARY
            key == null || key in setOf("OTHER_WORKOUT", "UNKNOWN") -> when {
                explicit && !supplementary -> ReadinessStrength.CONFIRMED
                sport == CompletedSportKind.STRENGTH || CoreTitle.containsMatchIn(name) -> ReadinessStrength.SUPPLEMENTARY
                else -> ReadinessStrength.UNKNOWN
            }
            else -> ReadinessStrength.UNKNOWN
        }
    }

    private fun localStrengthEvidence(workout: WorkoutSession, linked: SportSession?): ReadinessStrength {
        val valid = workout.entries.filter { it.done && it.exercise.isNotBlank() &&
            it.reps in 1..1000 && it.kg.isFinite() && it.kg in 0.0..2000.0 }
        if (valid.isEmpty()) return ReadinessStrength.UNKNOWN
        val onlyCore = valid.all { TrainingMapSupport.groupFor(it.exercise) == TrainingMapGroup.CORE }
        val title = normalized(workout.title)
        // A completed resistance/core workout really is strength: honor named strength
        // sessions, recorded resistance, or an explicit matching watch strength record.
        if (!onlyCore || clearlyStrength(title) || valid.any { it.kg > 0.0 } ||
            linked?.let { watchStrengthEvidence(it, kind(it)) == ReadinessStrength.CONFIRMED } == true)
            return ReadinessStrength.CONFIRMED
        return ReadinessStrength.SUPPLEMENTARY
    }

    private fun parse(value: String): Instant? = runCatching { Instant.parse(value) }.getOrNull()

    private fun kind(record: SportSession): CompletedSportKind = when (SportSessionPresentation.typeKey(record.activityType)) {
        "STRENGTH_TRAINING", "WEIGHTLIFTING", "CALISTHENICS" -> CompletedSportKind.STRENGTH
        "RUNNING" -> CompletedSportKind.RUN
        "RUNNING_TREADMILL" -> CompletedSportKind.TREADMILL
        "BIKING", "BIKING_STATIONARY" -> CompletedSportKind.CYCLING
        "STRETCHING", "YOGA", "PILATES" -> CompletedSportKind.MOBILITY
        "WALKING", "HIKING" -> CompletedSportKind.WALK
        "HIGH_INTENSITY_INTERVAL_TRAINING", "ELLIPTICAL", "ROWING_MACHINE", "STAIR_CLIMBING" -> CompletedSportKind.CARDIO
        null, "OTHER_WORKOUT", "UNKNOWN" -> {
            val title = Normalizer.normalize(record.title.lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
                .replace(Regex("\\p{M}+"), "")
            when {
                RunName.containsMatchIn(title) && (title.contains("biezni") || title.contains("treadmill")) -> CompletedSportKind.TREADMILL
                RunName.containsMatchIn(title) -> CompletedSportKind.RUN
                StrengthName.containsMatchIn(title) -> CompletedSportKind.STRENGTH
                MobilityName.containsMatchIn(title) -> CompletedSportKind.MOBILITY
                CycleName.containsMatchIn(title) -> CompletedSportKind.CYCLING
                else -> CompletedSportKind.OTHER
            }
        }
        else -> CompletedSportKind.OTHER
    }

    private val RunName = Regex("""\b(?:bieg\w*|run|running|jogging|jog)\b""")
    private val StrengthName = Regex("""\b(?:silow\w*|strength|weightlifting|kalistenik\w*|push|pull|legs|leg day)\b""")
    private val MobilityName = Regex("""\b(?:mobilnos\w*|mobility|stretch\w*|rozciag\w*|joga|yoga|pilates)\b""")
    private val CycleName = Regex("""\b(?:rower\w*|cycling|biking|bike)\b""")
}
