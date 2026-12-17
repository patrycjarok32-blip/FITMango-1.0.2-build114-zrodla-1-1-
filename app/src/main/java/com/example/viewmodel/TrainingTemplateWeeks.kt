package com.example.viewmodel

import java.time.LocalDate
import java.util.Locale
import java.util.UUID

internal data class TrainingTemplatePreview(
    val start: LocalDate,
    val end: LocalDate,
    val additions: List<SportPlan>,
    val duplicates: Int,
    val restDaysSkipped: Int,
)

internal object TrainingTemplateWeeks {
    const val MAX_WEEKS = 12

    // Keep the same spacing as the existing library. A longer imported sequence
    // uses a two-week block rather than squeezing extra sessions into one week.
    fun blockWeeks(templates: List<ImportedWorkoutTemplate>): Int = if (templates.size > 4) 2 else 1

    private fun sameSession(existing: SportPlan, proposed: SportPlan): Boolean =
        !existing.rest && existing.category == proposed.category &&
            existing.title.trim().equals(proposed.title, ignoreCase = true) &&
            existing.exercises.size == proposed.exercises.size &&
            existing.exercises.zip(proposed.exercises).all { (a, b) ->
                a.name.trim().lowercase(Locale.ROOT) == b.name.trim().lowercase(Locale.ROOT) &&
                    // A revised set count is still the same routine on an already planned day.
                    a.reps == b.reps
            }

    fun preview(
        templates: List<ImportedWorkoutTemplate>, firstDay: LocalDate, totalWeeks: Int, existing: List<SportPlan>,
    ): TrainingTemplatePreview {
        val block = blockWeeks(templates)
        require(templates.size in 1..7 && totalWeeks in block..MAX_WEEKS && totalWeeks % block == 0)
        val byDay = existing.groupBy { it.date }
        val additions = mutableListOf<SportPlan>()
        var duplicates = 0
        var rest = 0
        repeat(totalWeeks / block) { repeatIndex ->
            val start = firstDay.plusWeeks((repeatIndex * block).toLong())
            templates.forEachIndexed { index, template ->
                val date = start.plusDays(index * 2L).toString()
                val proposed = SportPlan(date, template.title.trim(), false, template.exercises)
                val current = byDay[date].orEmpty()
                when {
                    current.any { sameSession(it, proposed) } -> duplicates++
                    current.any { it.rest } -> rest++
                    else -> additions += proposed
                }
            }
        }
        return TrainingTemplatePreview(firstDay, firstDay.plusWeeks(totalWeeks.toLong()).minusDays(1), additions, duplicates, rest)
    }

    fun apply(current: SportsData, preview: TrainingTemplatePreview): SportsData =
        current.copy(plans = current.plans + preview.additions.map { it.copy(sessionId = UUID.randomUUID().toString()) })
}
