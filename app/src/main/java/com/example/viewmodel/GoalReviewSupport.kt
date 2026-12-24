package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import androidx.health.connect.client.records.ExerciseSessionRecord

internal data class GoalMeasure(val date: LocalDate, val value: Double)
internal data class GoalChange(val previous: GoalMeasure, val current: GoalMeasure) {
    val delta get() = current.value - previous.value
}
internal data class GoalLift(val exercise: String, val reps: Int, val change: GoalChange)
internal data class GoalRun(val fromKm: Double, val toKm: Double, val treadmill: Boolean, val pace: GoalChange)
internal data class GoalCycle(val fromDay: Int, val toDay: Int, val deltaKg: Double)
internal enum class GoalNextStep { ADD_WEIGH_IN, KEEP_PLAN, KEEP_BECAUSE_WAIST, REVIEW_LOGS, CHECK_AFTER_CHANGE, RECOMPOSITION_REVIEW }
internal data class GoalReview(val until: LocalDate, val weightCount: Int, val weightKgPerWeek: Double?,
    val waist: GoalChange?, val lifts: List<GoalLift>, val run: GoalRun?, val cycle: GoalCycle?, val cycleTracked: Boolean, val next: GoalNextStep)

internal object GoalReviewSupport {
    private fun date(raw: String) = runCatching { LocalDate.parse(raw) }.getOrNull()
    private fun exerciseKey(label: String) = label.trim().replace(Regex("\\s+"), " ").lowercase(Locale.ROOT)

    fun build(today: LocalDate, weights: List<WeightPoint>, measurements: List<BodyMeasurementEntity>,
        sports: SportsData, settings: EffectsSettings, goal: String?,
        zone: ZoneId = ZoneId.systemDefault(), analysisFloor: LocalDate? = null): GoalReview {
        val until = today.minusDays(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.SUNDAY))
        val from = maxOf(until.minusDays(27), analysisFloor ?: LocalDate.MIN)
        val allWeight = weights.mapNotNull { w ->
            date(w.date)?.takeIf { it <= until && (analysisFloor == null || it >= analysisFloor) && w.kg in 30.0..400.0 }?.let { GoalMeasure(it, w.kg) }
        }.distinctBy { it.date }.sortedBy { it.date }
        val recent = allWeight.filter { it.date >= from }
        val trend = if (recent.size >= 4 && recent.last().date >= until.minusDays(6) &&
            recent.last().date.toEpochDay() - recent.first().date.toEpochDay() >= 14
        ) EffectsSupport.trend(recent.map { WeightPoint(it.date.toString(), it.value) }) else null
        val waist = measurements.mapNotNull { row ->
            val d = EffectsSupport.normalizedDate(row.date)?.let(LocalDate::parse)
            d?.takeIf { it in from..until && row.waistCm in 30f..250f }
                ?.let { GoalMeasure(it, row.waistCm.toDouble()) to row.timestamp }
        }.sortedByDescending { it.second }.distinctBy { it.first.date }.map { it.first }.sortedBy { it.date }
        val waistChange = if (waist.size >= 2 && waist.last().date >= waist.first().date.plusDays(7))
            GoalChange(waist.first(), waist.last()) else null
        val changed = listOfNotNull(settings.goalChanged, settings.lastAdjustment).mapNotNull(::date)
            .any { it > from && it <= today } || (analysisFloor != null && analysisFloor > until.minusDays(27))
        val next = when {
            changed -> GoalNextStep.CHECK_AFTER_CHANGE
            goal == "Rekompozycja" -> GoalNextStep.RECOMPOSITION_REVIEW
            trend == null -> GoalNextStep.ADD_WEIGH_IN
            goal == "Redukcja" && trend <= -.1 -> GoalNextStep.KEEP_PLAN
            goal == "Redukcja" && abs(trend) < .1 && waistChange != null && waistChange.delta <= -1.0 &&
                waistChange.current.date >= until.minusDays(13) -> GoalNextStep.KEEP_BECAUSE_WAIST
            goal == "Budowanie masy" && trend >= .1 -> GoalNextStep.KEEP_PLAN
            goal == "Utrzymanie" && abs(trend) < .1 -> GoalNextStep.KEEP_PLAN
            else -> GoalNextStep.REVIEW_LOGS
        }
        return GoalReview(until, recent.size, trend, waistChange, lifts(sports.sets, from, until),
            runs(sports.history, from, until, zone), cycle(allWeight, settings.cycleStarts, until),
            settings.cycleStarts.isNotEmpty(), next)
    }

    private data class Lift(val name: String, val date: LocalDate, val reps: Int, val kg: Double)
    internal fun lifts(sets: List<SportSet>, from: LocalDate, until: LocalDate): List<GoalLift> {
        // Guided workouts already write completed sets into this same history.
        return sets.asSequence().mapNotNull { s -> date(s.date)?.let { Lift(s.exercise, it, s.reps, s.kg) } }
            .filter { it.name.isNotBlank() && it.date in from..until && it.kg in 0.0..2000.0 && it.reps in 1..1000 }
            .groupBy { exerciseKey(it.name) }.values.mapNotNull { exercise ->
                val days = exercise.groupBy { it.date }.toSortedMap()
                val current = days.keys.last()
                val latest = days.getValue(current).groupBy { it.reps }
                days.keys.reversed().drop(1).firstNotNullOfOrNull { previous ->
                    val previousSets = days.getValue(previous).filter { it.reps in latest }.groupBy { it.reps }
                    val comparable = latest.values.flatten().filter { it.reps in previousSets }.maxByOrNull { it.kg }
                        ?: return@firstNotNullOfOrNull null
                    val old = previousSets.getValue(comparable.reps).maxOf { it.kg }
                    GoalLift(comparable.name.trim(), comparable.reps,
                        GoalChange(GoalMeasure(previous, old), GoalMeasure(current, comparable.kg)))
                }
            }.sortedWith(compareByDescending<GoalLift> { it.change.current.date }.thenBy { exerciseKey(it.exercise) })
    }

    private data class Run(val start: Instant, val day: LocalDate, val km: Double, val treadmill: Boolean, val pace: Double)
    private fun runs(sessions: List<SportSession>, from: LocalDate, until: LocalDate, zone: ZoneId): GoalRun? {
        val valid = sessions.filter {
            val start = runCatching { Instant.parse(it.start) }.getOrNull() ?: return@filter false
            val end = runCatching { Instant.parse(it.end) }.getOrNull() ?: return@filter false
            start.atZone(zone).toLocalDate() in from..until && end.isAfter(start) &&
                end <= until.plusDays(1).atStartOfDay(zone).toInstant()
        }
        val runs = ActivityRecoverySupport.unique(valid).mapNotNull { s ->
            val treadmill = when (s.activityType) {
                ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> false
                ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL -> true
                else -> return@mapNotNull null // Do not guess running conditions from a custom title.
            }
            val km = s.distanceKm?.takeIf { it in 0.5..200.0 } ?: return@mapNotNull null
            val start = Instant.parse(s.start)
            val pace = Duration.between(start, Instant.parse(s.end)).seconds / km
            if (pace !in 120.0..1800.0) return@mapNotNull null
            Run(start, start.atZone(zone).toLocalDate(), km, treadmill, pace)
        }.sortedByDescending { it.start }
        val current = runs.firstOrNull() ?: return null
        val previous = runs.drop(1).firstOrNull {
            it.day < current.day && it.treadmill == current.treadmill &&
                abs(it.km - current.km) <= minOf(.5, current.km * .05)
        } ?: return null
        return GoalRun(previous.km, current.km, current.treadmill,
            GoalChange(GoalMeasure(previous.day, previous.pace), GoalMeasure(current.day, current.pace)))
    }

    private fun cycle(weights: List<GoalMeasure>, starts: List<String>, until: LocalDate): GoalCycle? {
        val dates = starts.mapNotNull(::date).filter { it <= until }.distinct().sorted()
        if (dates.size < 2) return null
        val current = dates.last()
        val previous = dates[dates.lastIndex - 1]
        val length = current.toEpochDay() - previous.toEpochDay()
        if (length !in 15L..60L) return null
        val lastDay = (until.toEpochDay() - current.toEpochDay() + 1).toInt()
        if (lastDay > length) return null
        val firstDay = (lastDay - 6).coerceAtLeast(1)
        fun samples(start: LocalDate) = weights.filter { it.date in start.plusDays(firstDay - 1L)..start.plusDays(lastDay - 1L) }
        val a = samples(previous)
        val b = samples(current)
        if (a.size < 2 || b.size < 2) return null
        return GoalCycle(firstDay, lastDay, b.map { it.value }.average() - a.map { it.value }.average())
    }
}
