package com.example.viewmodel

import com.example.data.MealPlanEntity
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal object MealSatietyClock {
    private const val MINUTE_MS = 60_000L
    private val timeFormat = DateTimeFormatter.ofPattern("HH:mm")
    private val dayFormat = DateTimeFormatter.ofPattern("dd.MM")

    fun markedNow(date: String, now: Long, zone: ZoneId, previous: Long? = null): Long? =
        previous ?: now.takeIf { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toString() == date }

    fun enteredTime(date: String, hour: String, minute: String, now: Long, zone: ZoneId, previous: Long? = null): Long? {
        val h = hour.toIntOrNull()?.takeIf { it in 0..23 } ?: return null
        val m = minute.toIntOrNull()?.takeIf { it in 0..59 } ?: return null
        val day = runCatching { LocalDate.parse(date) }.getOrNull() ?: return null
        val local = day.atTime(LocalTime.of(h, m))
        val possible = zone.rules.getValidOffsets(local).map { local.toInstant(it).toEpochMilli() }.filter { it <= now }
        return previous?.takeIf { it <= now && Instant.ofEpochMilli(it).atZone(zone).toLocalDateTime().withSecond(0).withNano(0) == local }
            ?: possible.firstOrNull()
    }

    fun timeLabel(time: Long, zone: ZoneId): String = Instant.ofEpochMilli(time).atZone(zone).format(timeFormat)

    fun estimatedEnd(start: Long, estimate: MealSatietyEstimate): Long =
        start + estimate.maximumMinutes * MINUTE_MS

    fun estimatedEndLabel(start: Long, estimate: MealSatietyEstimate, zone: ZoneId): String {
        val end = Instant.ofEpochMilli(estimatedEnd(start, estimate)).atZone(zone)
        val startDate = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        return end.format(timeFormat) +
            if (end.toLocalDate() == startDate) "" else " (" + end.format(dayFormat) + ")"
    }

    fun window(start: Long, estimate: MealSatietyEstimate, zone: ZoneId): String =
        window(start, estimate.minimumMinutes..estimate.maximumMinutes, zone)

    fun window(start: Long, minutes: IntRange, zone: ZoneId): String {
        val from = Instant.ofEpochMilli(start + minutes.first * MINUTE_MS).atZone(zone)
        val until = Instant.ofEpochMilli(start + minutes.last * MINUTE_MS).atZone(zone)
        val day = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        fun label(time: java.time.ZonedDateTime): String = time.format(timeFormat) +
            if (time.toLocalDate() == day) "" else " (" + time.format(dayFormat) + ")"
        return label(from) + "–" + label(until)
    }

    private val scheduleRange = Regex("""^\s*(?:[01]?\d|2[0-3]):[0-5]\d\s*[-–—]\s*([01]?\d|2[0-3]):([0-5]\d)\s*$""")

    data class PlannedHungerWindow(val finish: String, val window: String)

    // Use a scheduled end as an explicitly conditional example, never as a logged finish time.
    fun plannedWindow(schedule: String, estimate: MealSatietyEstimate): PlannedHungerWindow? {
        val match = scheduleRange.matchEntire(schedule) ?: return null
        val endMinutes = match.groupValues[1].toInt() * 60 + match.groupValues[2].toInt()
        fun label(minutes: Int): String = LocalTime.ofSecondOfDay((minutes % 1440) * 60L).format(timeFormat) +
            if (minutes >= 1440) " (następnego dnia)" else ""
        return PlannedHungerWindow(label(endMinutes),
            "${label(endMinutes + estimate.minimumMinutes)}–${label(endMinutes + estimate.maximumMinutes)}")
    }

    fun plannedHungerHint(schedule: String, estimate: MealSatietyEstimate): String? =
        plannedWindow(schedule, estimate)?.let { "Jeśli skończysz o ${it.finish}: głód może wrócić ok. ${it.window}." }

    fun latestFinished(meals: List<MealPlanEntity>, date: String, now: Long, zone: ZoneId = ZoneId.systemDefault()): MealPlanEntity? =
        meals.asSequence().filter { meal ->
            val finishedAt = meal.completedAtMillis
            meal.isCompleted && finishedAt != null && finishedAt in 1L..now &&
                (meal.completedDate == date || (meal.completedDate.isNullOrBlank() && meal.dayOfWeek == date &&
                    Instant.ofEpochMilli(finishedAt).atZone(zone).toLocalDate().toString() == date))
        }.maxWithOrNull(compareBy<MealPlanEntity> { it.completedAtMillis }.thenBy { it.id })

    /** Only carry a late dinner over midnight while a supported estimate could still be live. */
    fun sourceForToday(meals: List<MealPlanEntity>, today: LocalDate, now: Long): MealPlanEntity? {
        val date = today.toString()
        latestFinished(meals, date, now)?.let { return it }
        if (meals.any { it.isCompleted && (it.completedDate == date ||
                (it.completedDate.isNullOrBlank() && it.dayOfWeek == date)) }) return null
        val previous = latestFinished(meals, today.minusDays(1).toString(), now) ?: return null
        val finishedAt = previous.completedAtMillis ?: return null
        return previous.takeIf { now - finishedAt < MAX_MEAL_SATIETY_MINUTES * MINUTE_MS }
    }

    data class WholeMeal(val components: List<MealPlanEntity>, val last: MealPlanEntity) {
        val completedAtMillis: Long? get() = last.completedAtMillis
        val title: String get() = MealPlannerSupport.normalizeMealType(last.mealType)
        fun nutrition(recipes: List<com.example.data.RecipeEntity>, ingredients: List<com.example.data.RecipeIngredientEntity>) =
            IngredientSubstitutionSupport.totalMealNutrition(components, recipes, ingredients)
    }

    // Legacy entries remain intact: dishes in the same dated meal category count together.
    fun componentsOf(meal: MealPlanEntity, meals: List<MealPlanEntity>, date: String): List<MealPlanEntity> =
        meals.filter { entry ->
            (MealPlannerSupport.matchesDay(entry.dayOfWeek, date) ||
                (MealPlannerSupport.parsePlanDate(entry.dayOfWeek) == null && entry.completedDate == date)) &&
                MealPlannerSupport.matchesMealCategory(entry.mealType, meal.mealType)
        }

    fun wholeMeal(meal: MealPlanEntity, meals: List<MealPlanEntity>, date: String, now: Long): WholeMeal? {
        val components = componentsOf(meal, meals, date)
        if (components.isEmpty() || components.any { !it.isCompleted ||
                (it.completedDate != date && !(it.completedDate.isNullOrBlank() && it.dayOfWeek == date)) ||
                it.completedAtMillis == null || it.completedAtMillis !in 1L..now }) return null
        val last = components.maxWithOrNull(compareBy<MealPlanEntity> { it.completedAtMillis }.thenBy { it.id }) ?: return null
        return WholeMeal(components, last)
    }

    fun wholeMealForToday(meals: List<MealPlanEntity>, today: LocalDate, now: Long): WholeMeal? {
        val latest = sourceForToday(meals, today, now) ?: return null
        val date = latest.completedDate?.takeIf { it.isNotBlank() } ?: latest.dayOfWeek
        return wholeMeal(latest, meals, date, now)
    }

    fun upperLimitMinutesLeft(start: Long, estimate: MealSatietyEstimate, now: Long): Int? {
        if (now < start) return null
        val left = (estimatedEnd(start, estimate) - now).coerceAtLeast(0L)
        return ((left + MINUTE_MS - 1L) / MINUTE_MS).toInt()
    }

    fun elapsedFraction(start: Long, estimate: MealSatietyEstimate, now: Long): Float =
        ((now - start).toDouble() / (estimate.maximumMinutes * MINUTE_MS)).coerceIn(0.0, 1.0).toFloat()

    fun remaining(start: Long, estimate: MealSatietyEstimate, now: Long): String? {
        if (now < start) return null
        val elapsed = now - start
        val earliest = estimate.minimumMinutes * MINUTE_MS
        val latest = estimate.maximumMinutes * MINUTE_MS
        fun minutes(left: Long) = ((left + MINUTE_MS - 1L) / MINUTE_MS).toInt()
        return when {
            elapsed < earliest -> "Orientacyjnie zostało: " + formatSatietyDuration(minutes(earliest - elapsed)) +
                " – " + formatSatietyDuration(minutes(latest - elapsed))
            elapsed < latest -> "Trwa orientacyjny przedział · do końca ok. " + formatSatietyDuration(minutes(latest - elapsed))
            else -> "Orientacyjny przedział minął"
        }
    }
}
