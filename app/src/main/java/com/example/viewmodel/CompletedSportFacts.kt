package com.example.viewmodel

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.text.Normalizer
import java.util.Locale

enum class CompletedSportKind {
    STRENGTH, RUN, TREADMILL, MOBILITY, CYCLING, WALK, CARDIO, OTHER;

    val isRun: Boolean get() = this == RUN || this == TREADMILL
}
data class CompletedSportFact(val date: LocalDate, val kind: CompletedSportKind, val minutes: Long?, val distanceKm: Double?,
    val startedAtMillis: Long? = null, val title: String? = null)

/** A read-only projection of observed sessions, never targets, individual sets or unfulfilled plans. */
object CompletedSportFacts {
    fun rows(data: SportsData, workouts: List<WorkoutSession>, from: LocalDate, through: LocalDate,
        zone: ZoneId = ZoneId.systemDefault(), now: Instant = Instant.now()): List<CompletedSportFact> {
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
        strength.forEach { local ->
            val linked = (data.linkedWorkouts[local.id] ?: data.linkedActivities[local.plannedSessionId])?.let(historyById::get)
            if (linked != null && kind(linked) in setOf(CompletedSportKind.STRENGTH, CompletedSportKind.OTHER)) {
                val deduped = history.firstOrNull { record -> ActivityRecoverySupport.duplicate(record, linked) }
                if (deduped != null && usedRecords.add(deduped.id)) pairedSessions.add(local.id)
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
        possiblePairs.values.mapNotNull { it.singleOrNull() }.filter { occurrence[it.id] == 1 }
            .forEach { usedRecords.add(it.id) }
        val importedRows = history.filterNot { it.id in usedRecords }.map { record ->
            val start = requireNotNull(parse(record.start)); val end = requireNotNull(parse(record.end))
            val sport = kind(record)
            CompletedSportFact(start.atZone(zone).toLocalDate(), sport,
                Duration.between(start, end).toMinutes().takeIf { it > 0 },
                record.distanceKm?.takeIf { it.isFinite() && it > 0 && sport.isRun },
                start.toEpochMilli(), record.title.takeIf { it.isNotBlank() })
        }
        val localRows = strength.map {
            CompletedSportFact(Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate(), CompletedSportKind.STRENGTH,
                (WorkoutSessionStore.activeDurationMillis(it) / 60_000L).takeIf { minutes -> minutes > 0 }, null,
                it.started, it.title.takeIf { title -> title.isNotBlank() })
        }
        return (importedRows + localRows).sortedBy { it.date }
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
