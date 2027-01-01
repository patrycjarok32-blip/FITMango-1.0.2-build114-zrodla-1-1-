package com.example.viewmodel

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

/** A conservative, read-only estimate from actually recorded activity and dated sleep. */
object SportRecoveryAssessment {
    enum class Level { LIMITED, CAUTION, NO_CLEAR_WARNING }
    enum class Recommendation(val label: String, val advice: String) {
        NORMAL("Trening zgodnie z planem", "Brak wyraźnych sygnałów ostrzegawczych w odczytanych danych. Trenuj tylko, jeśli czujesz się dobrze."),
        LIGHT("Lżejszy trening", "Rozważ mniejszy ciężar, mniej serii lub spokojne cardio. Nie trzeba nadrabiać kroków."),
        REST("Rozważ odpoczynek", "Rozważ odpoczynek od mocnego treningu; jeśli masz ochotę, wybierz swobodny spacer lub mobilność."),
        UNKNOWN("Ograniczone dane", "Nie można wiarygodnie ocenić gotowości. Nie zwiększaj obciążenia tylko na podstawie tej karty.")
    }
    data class Result(val level: Level, val message: String, val activeDays: Int,
        val sleepEvidence: String, val activityEvidence: String, val readAt: Long,
        val cautionReason: String? = null,
        val recommendation: Recommendation = when (level) {
            Level.CAUTION -> Recommendation.REST
            Level.LIMITED -> Recommendation.UNKNOWN
            Level.NO_CLEAR_WARNING -> Recommendation.NORMAL
        },
        val stepsEvidence: String = "Kroki: brak porównania.",
        val trainingEvidence: String = "Trening: brak porównania.")

    private fun nights(data: SportsData, today: LocalDate, days: Long = 7L): List<ActivityDay> =
        data.daily.filter { it.date in today.minusDays(days - 1).toString()..today.toString() }
            .sortedWith(compareByDescending<ActivityDay> { it.date }.thenByDescending { it.readAt }).distinctBy { it.date }
            .filter { it.sleepMinutes?.let { minutes -> minutes in 1L..1440L } == true }

    private fun hardDays(workouts: List<WorkoutSession>, from: LocalDate, today: LocalDate,
        now: Instant, zone: ZoneId): Int = workouts.filter {
            it.started > 0L && it.ended >= it.started && Instant.ofEpochMilli(it.ended) <= now &&
                it.effort in 8..10 && it.entries.any { entry -> entry.done } &&
                Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() in from..today
        }.map { Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() }.distinct().size

    // Heuristic comparison, not a validated readiness score. Never compare an unfinished day
    // of steps with a full day, infer missing readings as zero or turn ordinary walking into a hard workout.
    private data class Movement(
        val stepEvidence: String, val stepsElevated: Boolean, val stepsComparable: Boolean,
        val trainingEvidence: String, val trainingElevated: Boolean, val recentTrainingDays: Int,
        val trainingFresh: Boolean
    )
    private fun movement(data: SportsData, rows: List<CompletedSportFact>, today: LocalDate,
        now: Instant, zone: ZoneId): Movement {
        val first = today.minusDays(14)
        val daily = data.daily.filter { it.date in first.toString()..today.toString() }
            .filter { it.readAt == 0L || it.readAt <= now.toEpochMilli() }
            .sortedByDescending { it.readAt }.distinctBy { it.date }
        // A zero aggregate can reflect absence of a worn device; it is not proof of inactivity.
        val steps = daily.filter { (it.steps ?: 0L) in 1L..100_000L }
        val previous = steps.filter { it.date < today.minusDays(7).toString() }
        val recent = steps.filter { it.date in today.minusDays(7).toString()..today.minusDays(1).toString() }
        val lastThree = recent.filter { it.date >= today.minusDays(3).toString() }
        val typical = previous.takeIf { it.size >= 5 }?.mapNotNull { it.steps }?.average()
        val recentMean = recent.takeIf { it.size >= 5 }?.mapNotNull { it.steps }?.average()
        val lastThreeMean = lastThree.takeIf { it.size >= 2 }?.mapNotNull { it.steps }?.average()
        val comparable = typical != null && recentMean != null && lastThreeMean != null
        val elevatedRecentSteps = comparable && typical != null && lastThreeMean != null &&
            lastThreeMean >= typical * 1.30 && lastThreeMean >= typical + 2000
        val currentStepRow = steps.firstOrNull { it.date == today.toString() }
        val currentSteps = currentStepRow?.steps
        // A high partial count can already exceed the normal full day; a low partial count proves nothing.
        val elevatedTodaySteps = typical != null && currentSteps != null && currentStepRow != null && currentStepRow.readAt > 0L &&
            Instant.ofEpochMilli(currentStepRow.readAt).atZone(zone).toLocalDate() == today &&
            currentSteps >= typical * 1.30 && currentSteps >= typical + 2000
        val stepEvidence = buildString {
            append("Kroki: ")
            append(if (recentMean != null) "średnio ${recentMean.roundToInt()} dziennie (${recent.size}/7 dni)" else
                "za mało odczytanych pełnych dni (${recent.size}/7)")
            if (typical != null) append(" • poprzednie 7 dni: ${typical.roundToInt()} (${previous.size}/7)")
            if (comparable && lastThreeMean != null) append(" • ostatnie 3 dni: ${lastThreeMean.roundToInt()} (${lastThree.size}/3)")
            if (elevatedRecentSteps) append(" • więcej niż zwykle")
            if (currentSteps != null) append(" • dziś: $currentSteps (niepełny dzień)")
            if (elevatedTodaySteps) append(" • dziś już ponad typową pełną dobę")
            append(". Dzisiejsze kroki poza średnią.")
        }
        val training = rows.filter { it.strengthConfirmedForReadiness || it.kind in setOf(CompletedSportKind.STRENGTH, CompletedSportKind.RUN,
            CompletedSportKind.TREADMILL, CompletedSportKind.CYCLING, CompletedSportKind.CARDIO) }
        // CompletedSportFacts removes linked/local duplicates. Also union overlapping time spans
        // for the comparison rather than summing watch recordings of simultaneous activities.
        fun minutes(from: LocalDate, to: LocalDate): Long {
            val intervals = training.filter { it.date in from..to }.mapNotNull { row ->
                val start = row.startedAtMillis ?: return@mapNotNull null
                val duration = row.minutes?.takeIf { it in 1L..1440L } ?: return@mapNotNull null
                start to (start + duration * 60_000L)
            }.sortedBy { it.first }
            var total = 0L
            var start = 0L
            var end = 0L
            for ((a, b) in intervals) {
                if (a > end) {
                    total += end - start
                    start = a
                    end = b
                } else end = maxOf(end, b)
            }
            return (total + end - start) / 60_000L
        }
        val previousMinutes = minutes(first, today.minusDays(8))
        val recentMinutes = minutes(today.minusDays(7), today.minusDays(1))
        val previousDays = training.filter { it.date in first..today.minusDays(8) }.map { it.date }.distinct().size
        val currentDays = training.filter { it.date in today.minusDays(7)..today.minusDays(1) }.map { it.date }.distinct().size
        val recentTrainingDays = training.filter { it.date in today.minusDays(3)..today }.map { it.date }.distinct().size
        val trainingFresh = data.updated > 0L && data.updated <= now.toEpochMilli() &&
            Instant.ofEpochMilli(data.updated).atZone(zone).toLocalDate() == today
        val trainingElevated = trainingFresh && previousDays >= 2 && previousMinutes >= 60L &&
            recentMinutes >= previousMinutes * 1.35 && recentMinutes >= previousMinutes + 60L
        val trainingEvidence = "Siła i cardio: $recentMinutes min ($currentDays dni) w ostatnich 7 pełnych dniach" +
            " • poprzednie 7 dni: $previousMinutes min ($previousDays dni)" +
            (if (trainingElevated) " • więcej niż zwykle" else "") +
            ". Czas zapisanych sesji (także dodatkowych), nie miara intensywności; brak zapisu nie oznacza odpoczynku."
        return Movement(stepEvidence, elevatedRecentSteps || elevatedTodaySteps, comparable, trainingEvidence, trainingElevated,
            recentTrainingDays, trainingFresh)
    }

    fun estimate(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList(),
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Result {
        val observed = data.copy(daily = data.daily.filter { it.readAt == 0L || it.readAt <= now.toEpochMilli() })
        val history = nights(observed, today, 14)
        val nights = history.filter { it.date >= today.minusDays(6).toString() }
        val current = nights.firstOrNull { it.date == today.toString() }
        val recent = nights.filter { it.date >= today.minusDays(2).toString() }
        val sleep = current?.sleepMinutes
        val rows = CompletedSportFacts.readinessRows(data, workouts, today.minusDays(14), today, zone, now)
        val movement = movement(data, rows, today, now, zone)
        val recentRows = rows.filter { it.date >= today.minusDays(3) }
        val activeDays = recentRows.filter { it.date < today }.map { it.date }.distinct().size
        val previousRows = recentRows.filter { it.date < today }
        val confirmedStrength = previousRows.filter { it.strengthConfirmedForReadiness }
        val strengthDays = confirmedStrength.map { it.date }.distinct().size
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        val weekStrengthDays = rows.filter { it.date in monday..today && it.strengthConfirmedForReadiness }
            .map { it.date }.distinct().size
        val uncertainStrength = previousRows.filter { it.strengthUncertainForReadiness }
        val strengthDetail = (3L downTo 1L).map { offset -> today.minusDays(offset) }.joinToString("\n") { day ->
                val confirmed = confirmedStrength.filter { it.date == day }
                val uncertain = uncertainStrength.filter { it.date == day }
                val recorded = previousRows.filter { it.date == day }
                fun titles(facts: List<CompletedSportFact>) = facts
                    .map { fact -> "${fact.title ?: "sesja"} (${fact.source ?: "zapis"})" }
                    .distinct().let { names ->
                        names.take(3).joinToString("; ") + if (names.size > 3) " +${names.size - 3}" else ""
                    }
                buildString {
                    append("$day: ")
                    if (confirmed.isNotEmpty()) append("siłowy – ${titles(confirmed)}")
                    else append("brak potwierdzonego treningu siłowego")
                    if (uncertain.isNotEmpty()) append(" • dodatkowa / niejednoznaczna sesja – ${titles(uncertain)}")
                    val other = recorded.filterNot { it.strengthConfirmedForReadiness || it.strengthUncertainForReadiness }
                    if (other.isNotEmpty()) append(" • inna aktywność – ${titles(other)}")
                    if (recorded.isEmpty()) append(" • brak zapisów")
                }
            }
        val hard = hardDays(workouts, today.minusDays(2), today, now, zone)
        val sleepAverage = nights.takeIf { it.isNotEmpty() }?.mapNotNull { it.sleepMinutes }?.average()?.roundToInt()
        val sleepAverageText = sleepAverage?.let { " • średnio ${it / 60} h ${it % 60} min (${nights.size}/7 nocy)" +
            if (nights.any { night -> night.sleepEstimated }) " (część oszacowana)" else "" } ?: ""
        val sleepEvidence = (when {
            sleep != null -> "Sen dziś: ${sleep / 60} h ${sleep % 60} min" +
                if (current?.sleepEstimated == true) " (szacunek)" else ""
            nights.isNotEmpty() -> "Brak snu dziś • ostatni odczyt ${nights.first().date}: " +
                "${nights.first().sleepMinutes!! / 60} h ${nights.first().sleepMinutes!! % 60} min"
            else -> "Sen: brak odczytu z ostatnich 7 dni."
        }) + sleepAverageText
        val activityEvidence = "Zapisane aktywne dni: $activeDays/3 (poprzednie dni)" +
            (if (hard > 0) " • wysiłek 8–10/10: $hard dni (ostatnie 3 dni)" else "") +
            (if (recentRows.any { it.date == today }) " • aktywność także dziś" else "") +
            " • potwierdzone dni treningu siłowego: $strengthDays/3 (poprzednie dni) • od poniedziałku: $weekStrengthDays. Brak zapisu nie oznacza odpoczynku.\n" + strengthDetail
        val readAt = listOfNotNull(data.healthUpdated, data.updated, nights.firstOrNull()?.readAt)
            .filter { it > 0L && it <= now.toEpochMilli() }.maxOrNull() ?: 0L
        val shortRecent = recent.count { it.sleepMinutes!! < 360L }
        val freshRead = readAt > 0L && Instant.ofEpochMilli(readAt).atZone(zone).toLocalDate() == today
        // Compare only dated, non-estimated readings with a sufficiently observed personal baseline.
        val previousWeek = history.filter { it.date < today.minusDays(6).toString() && !it.sleepEstimated }
        val baseline = previousWeek.takeIf { it.size >= 3 }?.mapNotNull { it.sleepMinutes }?.average()
        val belowBaseline = baseline?.let { mean -> recent.count {
            !it.sleepEstimated && it.sleepMinutes!! <= mean - 60.0
        } } ?: 0
        val shorterThanUsual = current != null && !current.sleepEstimated && baseline != null &&
            sleep != null && sleep <= baseline - 60.0 && belowBaseline >= 2
        val reason = when {
            sleep != null && sleep < 360L -> "Krótki sen: ${sleep / 60} h ${sleep % 60} min" +
                if (current?.sleepEstimated == true) " (szacunek)." else "."
            shortRecent >= 2 -> "Krótki sen: $shortRecent odczytane noce w ostatnich 3 dniach."
            hard >= 2 -> "Wysoki zapisany wysiłek w $hard dniach treningu."
            strengthDays == 3 -> "Potwierdzono trening siłowy w każdym z 3 poprzednich dni."
            shorterThanUsual -> "Dwie lub więcej ostatnich nocy o co najmniej godzinę krótszych od Twojej poprzedniej średniej."
            else -> null
        }
        // Two or more short nights (7–9 hours is usual adult guidance), rising recorded
        // training volume, and unusually high step counts are contextual signals, not diagnoses.
        val shorterNights = recent.count { it.sleepMinutes!! < 420L }
        val sleepConcern = sleep != null && sleep < 420L || shorterNights >= 2
        val highCombinedLoad = movement.stepsElevated &&
            (movement.trainingElevated || movement.recentTrainingDays >= 2)
        val extraReason = when {
            reason != null -> null
            highCombinedLoad && sleepConcern -> "Więcej kroków niż zwykle, kilka dni treningowych i krótszy sen."
            highCombinedLoad -> "Więcej kroków niż zwykle oraz większe lub częste obciążenie treningowe."
            movement.trainingElevated -> "Więcej minut siły i cardio niż w poprzednim tygodniu."
            shorterNights >= 2 -> "Dwie lub więcej odczytanych nocy poniżej 7 godzin."
            sleepConcern && movement.recentTrainingDays >= 2 -> "Krótszy sen i trening w kilku ostatnich dniach."
            sleepConcern -> "Ostatni odczyt snu poniżej 7 godzin."
            else -> null
        }
        val caution = reason ?: extraReason
        val level = when {
            caution != null -> Level.CAUTION
            sleep == null || !freshRead -> Level.LIMITED
            else -> Level.NO_CLEAR_WARNING
        }
        val currentSleepFresh = current != null && current.readAt > 0L && current.readAt <= now.toEpochMilli() &&
            Instant.ofEpochMilli(current.readAt).atZone(zone).toLocalDate() == today
        val recommendation = when {
            sleep != null && sleep < 360L || shortRecent >= 2 || hard >= 2 || strengthDays == 3 ||
                highCombinedLoad && sleepConcern -> Recommendation.REST
            caution != null || sleepConcern -> Recommendation.LIGHT
            level == Level.LIMITED || !movement.stepsComparable || !movement.trainingFresh ||
                !currentSleepFresh || current?.sleepEstimated != false -> Recommendation.UNKNOWN
            else -> Recommendation.NORMAL
        }
        return Result(level, recommendation.advice, activeDays, sleepEvidence, activityEvidence, readAt, caution,
            recommendation, movement.stepEvidence, movement.trainingEvidence)
    }

    data class LighterWeek(val evidence: String) {
        val advice: String = "Rozważ lżejszy tydzień: mniej serii lub mniejszy ciężar i spokojniejszy ruch. Plan pozostaje bez zmian."
    }
    fun lighterWeek(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList(),
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): LighterWeek? {
        // An objective repeated loss of reps under comparable conditions only becomes a
        // deload suggestion when the recorded context also indicates strain or low recovery.
        val declines = StrengthPerformanceTrend.declines(data, today, workouts, now, zone)
        if (declines.isNotEmpty()) {
            val recovery = estimate(data, today, workouts, now, zone)
            val supported = declines.firstOrNull {
                recovery.level == Level.CAUTION || it.recentHighEffort
            }
            if (supported != null) {
                val context = recovery.cautionReason
                    ?: "W dwóch ostatnich sesjach zapisano duży wysiłek lub mały zapas powtórzeń."
                return LighterWeek("Powtarzalnie słabszy wynik z 4 porównywalnych sesji. ${supported.evidence} $context")
            }
        }
        val nights = nights(data.copy(daily = data.daily.filter { it.readAt == 0L || it.readAt <= now.toEpochMilli() }), today)
        val short = nights.count { it.sleepMinutes!! < 360L }
        val recentShort = nights.any { it.date >= today.minusDays(1).toString() && it.sleepMinutes!! < 360L }
        val hard = hardDays(workouts, today.minusDays(6), today, now, zone)
        if (!recentShort) return null
        if (short >= 3 || short >= 2 && hard >= 2) return LighterWeek(
            "Ostatnie 7 dni: krótki sen w $short z ${nights.size} odczytanych nocy" +
                (if (hard >= 2) "; wysiłek 8–10/10 w $hard dniach treningu." else "."))
        return null
    }
}
