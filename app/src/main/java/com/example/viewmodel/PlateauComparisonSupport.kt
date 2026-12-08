package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit

internal object PlateauComparisonSupport {
    data class Period(
        val calendarDays: Int,
        val approvedFoodDays: Int,
        val completeFoodDays: Int,
        val averageCompleteKcal: Double?,
        val stepsDays: Int,
        val averageDailySteps: Double?,
        val recordedActivities: Int,
        val completedStrengthWorkouts: Int,
        val waist: Waist?,
    )
    data class Waist(val firstDate: String, val lastDate: String, val changeCm: Double)

    fun intakeDifference(before: Period, after: Period): Double? {
        val left = before.averageCompleteKcal ?: return null
        val right = after.averageCompleteKcal ?: return null
        if (listOf(before, after).any { it.completeFoodDays < 7 || it.completeFoodDays * 4 < it.calendarDays * 3 }) return null
        return right - left
    }

    fun period(from: LocalDate, through: LocalDate, diary: List<HabitDay>, approvals: List<EnergyConfirmation>,
        sports: SportsData, workouts: List<WorkoutSession>, measurements: List<BodyMeasurementEntity>,
        zone: ZoneId = ZoneId.systemDefault()): Period {
        val range = from.toString()..through.toString()
        val approval = approvals.associateBy { it.date }
        val food = diary.filter { it.date in range }.distinctBy { it.date }
            .filter { WeeklyEnergySupport.isFoodConfirmed(it, approval[it.date]) }
        val complete = food.filter { it.nutritionComplete }
        val steps = sports.daily.filter { it.date in range && it.steps != null && it.steps >= 0L }
            .groupBy { it.date }.values.mapNotNull { values -> values.maxByOrNull { it.readAt }?.steps }
        val activities = sports.history.filter { session ->
            runCatching {
                val start = Instant.parse(session.start)
                val end = Instant.parse(session.end)
                start < end && start.atZone(zone).toLocalDate().toString() in range
            }.getOrDefault(false)
        }
        val strength = workouts.filter { it.date in range && it.ended > it.started && it.entries.any { entry -> entry.done } }
            .distinctBy { it.id }
        val waist = measurements.filter { it.date in range && it.waistCm.isFinite() && it.waistCm > 0f }
            .groupBy { it.date }.values.map { rows -> rows.maxWith(compareBy<BodyMeasurementEntity> { it.timestamp }.thenBy { it.id }) }
            .sortedBy { it.date }.takeIf { it.size >= 2 }?.let { rows ->
                Waist(rows.first().date, rows.last().date, rows.last().waistCm.toDouble() - rows.first().waistCm.toDouble())
            }
        return Period(
            ChronoUnit.DAYS.between(from, through).toInt() + 1, food.size, complete.size,
            complete.map { it.calories }.takeIf { it.isNotEmpty() }?.average(),
            steps.size, steps.takeIf { it.isNotEmpty() }?.average(),
            ActivityRecoverySupport.unique(activities).size, strength.size, waist,
        )
    }
}
