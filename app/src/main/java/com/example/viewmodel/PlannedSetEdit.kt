package com.example.viewmodel

import java.time.LocalDate

internal const val MAX_PLANNED_SETS = 12

internal fun editablePlannedSets(plan: SportPlan, workouts: List<WorkoutSession>, today: LocalDate): Boolean =
    !plan.rest && plan.category == "Siłowy" && plan.exercises.isNotEmpty() &&
        runCatching { LocalDate.parse(plan.date) >= today }.getOrDefault(false) &&
        workouts.none { workout ->
            (plan.sessionId.isNotBlank() && workout.plannedSessionId == plan.sessionId) ||
                (workout.plannedSessionId.isBlank() && workout.date == plan.date &&
                    workout.title.equals(plan.title, ignoreCase = true))
        }

internal fun applyPlannedSetCounts(
    current: SportsData,
    expected: SportPlan,
    counts: List<Int>,
    workouts: List<WorkoutSession>,
    today: LocalDate,
): SportsData {
    require(editablePlannedSets(expected, workouts, today)) {
        "Możesz zmienić serie tylko przed rozpoczęciem zaplanowanego treningu siłowego."
    }
    require(counts.size == expected.exercises.size && counts.all { it in 1..MAX_PLANNED_SETS })
    val matches = current.plans.withIndex().filter { (_, plan) ->
        if (expected.sessionId.isNotBlank()) plan.sessionId == expected.sessionId else plan == expected
    }
    val match = matches.singleOrNull()?.takeIf { it.value == expected }
        ?: error("Plan sesji zmienił się. Otwórz edycję ponownie.")
    val revised = expected.copy(exercises = expected.exercises.mapIndexed { index, exercise ->
        exercise.copy(sets = counts[index])
    })
    return current.copy(plans = current.plans.toMutableList().also { it[match.index] = revised })
}
