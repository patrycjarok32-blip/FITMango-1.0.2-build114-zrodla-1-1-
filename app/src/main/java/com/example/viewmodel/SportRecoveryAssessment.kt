package com.example.viewmodel

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** A conservative, read-only estimate from actually recorded activity and dated sleep. */
object SportRecoveryAssessment {
    enum class Level { LIMITED, CAUTION, NO_CLEAR_WARNING }
    data class Result(val level: Level, val message: String, val activeDays: Int,
        val sleepEvidence: String, val activityEvidence: String, val readAt: Long,
        val cautionReason: String? = null)

    private fun nights(data: SportsData, today: LocalDate, days: Long = 7L): List<ActivityDay> =
        data.daily.filter { it.date in today.minusDays(days - 1).toString()..today.toString() &&
            it.sleepMinutes?.let { minutes -> minutes in 1L..1440L } == true }
            .sortedWith(compareByDescending<ActivityDay> { it.date }.thenByDescending { it.readAt }).distinctBy { it.date }

    private fun hardDays(workouts: List<WorkoutSession>, from: LocalDate, today: LocalDate,
        now: Instant, zone: ZoneId): Int = workouts.filter {
            it.started > 0L && it.ended >= it.started && Instant.ofEpochMilli(it.ended) <= now &&
                it.effort in 8..10 && it.entries.any { entry -> entry.done } &&
                Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() in from..today
        }.map { Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() }.distinct().size

    fun estimate(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList(),
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): Result {
        val history = nights(data, today, 14)
        val nights = history.filter { it.date >= today.minusDays(6).toString() }
        val current = nights.firstOrNull { it.date == today.toString() }
        val recent = nights.filter { it.date >= today.minusDays(2).toString() }
        val sleep = current?.sleepMinutes
        val rows = CompletedSportFacts.rows(data, workouts, today.minusDays(3), today, zone, now)
        val activeDays = rows.filter { it.date < today }.map { it.date }.distinct().size
        val strengthDays = rows.filter { it.date < today && it.kind == CompletedSportKind.STRENGTH }.map { it.date }.distinct().size
        val hard = hardDays(workouts, today.minusDays(2), today, now, zone)
        val sleepEvidence = when {
            sleep != null -> "Sen dziś: ${sleep / 60} h ${sleep % 60} min" +
                if (current?.sleepEstimated == true) " (szacunek)" else ""
            nights.isNotEmpty() -> "Brak snu dziś • ostatni odczyt ${nights.first().date}: " +
                "${nights.first().sleepMinutes!! / 60} h ${nights.first().sleepMinutes!! % 60} min"
            else -> "Sen: brak odczytu z ostatnich 7 dni."
        }
        val activityEvidence = "Zapisane aktywne dni: $activeDays/3 (poprzednie dni)" +
            (if (hard > 0) " • wysiłek 8–10/10: $hard dni (ostatnie 3 dni)" else "") +
            (if (rows.any { it.date == today }) " • aktywność także dziś" else "") +
            " • dni siłowe: $strengthDays. Brak zapisu nie oznacza odpoczynku."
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
            strengthDays == 3 -> "Trening siłowy w każdym z 3 poprzednich dni."
            shorterThanUsual -> "Dwie lub więcej ostatnich nocy o co najmniej godzinę krótszych od Twojej poprzedniej średniej."
            else -> null
        }
        val level = when {
            reason != null -> Level.CAUTION
            sleep == null || !freshRead -> Level.LIMITED
            else -> Level.NO_CLEAR_WARNING
        }
        val message = when (level) {
            Level.CAUTION -> "Rozważ odpoczynek lub lżejszą aktywność."
            Level.LIMITED -> "Ograniczone dane. Bez pewnej oceny; zachowaj ostrożność z obciążeniem."
            Level.NO_CLEAR_WARNING -> "Brak wyraźnych sygnałów ostrzegawczych w odczytanych danych."
        }
        return Result(level, message, activeDays, sleepEvidence, activityEvidence, readAt, reason)
    }

    data class LighterWeek(val evidence: String) {
        val advice: String = "Rozważ lżejszy tydzień: mniej serii lub mniejszy ciężar i spokojniejszy ruch. Plan pozostaje bez zmian."
    }
    fun lighterWeek(data: SportsData, today: LocalDate, workouts: List<WorkoutSession> = emptyList(),
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): LighterWeek? {
        val nights = nights(data, today)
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
