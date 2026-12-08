package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeIngredientEntity
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Read-only checks of actual saved records. No guesses about missing observations or the cause of a trend. */
internal object PlateauAuditSupport {
    data class Result(
        val uncheckedEnergyDates: List<LocalDate>,
        val missingEnergyDates: List<LocalDate>,
        val partialEnergyDates: List<LocalDate>,
        val overlappingSessionsDates: List<LocalDate>,
        val estimatedPortionDates: List<LocalDate>,
        val healthConnectBalanceDates: List<LocalDate>,
        val approvedFoodDates: List<LocalDate>,
    )

    fun analyze(
        from: LocalDate,
        through: LocalDate,
        today: LocalDate,
        diary: List<HabitDay>,
        energy: List<DailyEnergy>,
        confirmations: List<EnergyConfirmation>,
        sessions: List<SportSession>,
        meals: List<MealPlanEntity>,
        ingredients: List<RecipeIngredientEntity>,
        zone: ZoneId = ZoneId.systemDefault(),
    ): Result {
        val end = minOf(through, today.minusDays(1))
        val dates = if (end < from) emptyList() else
            (0L..ChronoUnit.DAYS.between(from, end)).map(from::plusDays)
        if (dates.isEmpty()) return Result(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        val dateSet = dates.toHashSet()
        val diaryByDay = diary.distinctBy { it.date }.associateBy { it.date }
        val approvalsByDay = confirmations.associateBy { it.date }
        val energyByDay = energy.groupBy { it.date }.mapValues { (_, records) -> records.maxBy { it.syncedAt } }

        val approved = dates.filter { date ->
            val key = date.toString()
            diaryByDay[key]?.let { WeeklyEnergySupport.isFoodConfirmed(it, approvalsByDay[key]) } == true
        }
        val unchecked = dates.filter { it.toString() !in energyByDay }
        val missing = dates.filter { date ->
            val row = energyByDay[date.toString()]
            row != null && !usablePositiveKcal(row)
        }
        val partial = dates.filter { date ->
            val row = energyByDay[date.toString()]
            usablePositiveKcal(row) && row?.fullDayWindow == false
        }
        val estimatedRows = ingredients.filter { it.recipeId < 0 && it.foodName == PlateWeightSupport.RECORD }
            .groupBy { it.recipeId }
        val estimated = meals.mapNotNull { meal ->
            val date = meal.completedDate?.let(::parseDate) ?: return@mapNotNull null
            if (meal.id <= 0L || !meal.isCompleted || date !in dateSet || LegacyPlanDates.knownDate(meal) != date) return@mapNotNull null
            date.takeIf { PlateWeightSupport.entry(meal, estimatedRows[-meal.id].orEmpty())?.estimated == true }
        }.distinct().sorted()

        return Result(
            uncheckedEnergyDates = unchecked,
            missingEnergyDates = missing,
            partialEnergyDates = partial,
            overlappingSessionsDates = overlapDates(sessions, dateSet, zone),
            estimatedPortionDates = estimated,
            // A food approval and a complete daily estimate are separate requirements.
            healthConnectBalanceDates = approved.filter {
                val row = energyByDay[it.toString()]
                row?.fullDayWindow == true && usablePositiveKcal(row)
            },
            approvedFoodDates = approved,
        )
    }

    private fun parseDate(raw: String): LocalDate? = runCatching { LocalDate.parse(raw) }.getOrNull()
    private fun usablePositiveKcal(row: DailyEnergy?): Boolean =
        row?.totalKcal?.let { it.isFinite() && it > 0.0 } == true

    private data class Timed(val session: SportSession, val start: Instant, val end: Instant)
    private fun overlapDates(sessions: List<SportSession>, range: Set<LocalDate>, zone: ZoneId): List<LocalDate> {
        val items = sessions.asSequence()
            .filter { it.id.isNotBlank() && !ActivityRecoverySupport.manual(it) && it.source.isNotBlank() &&
                !it.source.lowercase(Locale.ROOT).startsWith("wpis ręczny") }
            .distinctBy { it.id }.mapNotNull { session ->
                val start = runCatching { Instant.parse(session.start) }.getOrNull() ?: return@mapNotNull null
                val end = runCatching { Instant.parse(session.end) }.getOrNull() ?: return@mapNotNull null
                if (end <= start) return@mapNotNull null
                Timed(session, start, end)
            }.sortedBy { it.start }.toList()
        val result = mutableSetOf<LocalDate>()
        items.forEachIndexed { index, a ->
            for (next in index + 1 until items.size) {
                val b = items[next]
                // Exact copies are usually removed on import. Also expose close overlaps that remain.
                if (b.start >= a.end || b.start.epochSecond - a.start.epochSecond > 600L) break
                val date = b.start.atZone(zone).toLocalDate()
                if (date !in range || date in result) continue
                // For generic/unknown activities, identical type alone is insufficient.
                val titlesAgree = a.session.title.isNotBlank() &&
                    a.session.title.trim().equals(b.session.title.trim(), ignoreCase = true)
                val specificType = a.session.activityType != null &&
                    a.session.activityType == b.session.activityType &&
                    a.session.activityType != androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
                val differentKnownTypes = a.session.activityType != null && b.session.activityType != null &&
                    a.session.activityType != b.session.activityType
                val shared = minOf(a.end, b.end).epochSecond - b.start.epochSecond
                val longest = maxOf(a.end.epochSecond - a.start.epochSecond, b.end.epochSecond - b.start.epochSecond)
                val closeEnd = kotlin.math.abs(a.end.epochSecond - b.end.epochSecond) <= 600L
                if (!differentKnownTypes && (specificType || titlesAgree) && closeEnd &&
                    longest > 0L && shared.toDouble() / longest >= .85) {
                    // This flags similar recordings, not an error in Health Connect's daily aggregate.
                    result.add(date)
                }
            }
        }
        return result.sorted()
    }
}
