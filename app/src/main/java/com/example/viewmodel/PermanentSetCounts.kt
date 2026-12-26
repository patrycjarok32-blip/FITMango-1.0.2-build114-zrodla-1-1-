package com.example.viewmodel

import java.time.LocalDate
import java.util.Locale

/** Saved default for one exercise in a specific recurring routine, not all uses of that exercise. */
data class PermanentSetCount(
    val title: String, val exerciseNames: List<String>, val repetitions: List<Int>,
    val exerciseIndex: Int, val sets: Int,
)

internal object PermanentSetCounts {
    private fun normalized(name: String) = name.trim().lowercase(Locale.ROOT)
    private fun key(title: String, exercises: List<PlannedExercise>, index: Int, sets: Int) =
        PermanentSetCount(normalized(title), exercises.map { normalized(it.name) },
            exercises.map { it.reps }, index, sets)
    private fun matches(rule: PermanentSetCount, title: String, exercises: List<PlannedExercise>) =
        rule.title == normalized(title) && rule.exerciseNames == exercises.map { normalized(it.name) } &&
            rule.repetitions == exercises.map { it.reps }

    fun apply(rules: List<PermanentSetCount>, title: String, exercises: List<PlannedExercise>): List<PlannedExercise> =
        exercises.mapIndexed { index, exercise ->
            val count = rules.filter { it.exerciseIndex == index && matches(it, title, exercises) }
                .maxOfOrNull { it.sets } ?: exercise.sets
            exercise.copy(sets = maxOf(exercise.sets, count))
        }

    fun apply(rules: List<PermanentSetCount>, plan: SportPlan): SportPlan =
        if (plan.rest || plan.category != "Siłowy") plan else plan.copy(exercises = apply(rules, plan.title, plan.exercises))

    fun applyTemplates(rules: List<PermanentSetCount>, templates: List<ImportedWorkoutTemplate>) =
        templates.map { it.copy(exercises = apply(rules, it.title, it.exercises)) }

    private fun source(data: SportsData, session: WorkoutSession): SportPlan? =
        data.plans.filter { plan ->
            !plan.rest && plan.category == "Siłowy" && plan.date == session.date &&
                (if (session.plannedSessionId.isNotBlank()) plan.sessionId == session.plannedSessionId
                else plan.title == session.title && plan.sessionId.isBlank())
        }.singleOrNull()

    fun canSave(data: SportsData, session: WorkoutSession, exercise: String): Boolean =
        source(data, session)?.exercises?.count { it.name == exercise } == 1

    fun save(data: SportsData, active: WorkoutSession, exercise: String,
             sessions: List<WorkoutSession>, today: LocalDate): SportsData {
        val plan = source(data, active) ?: return data
        val index = plan.exercises.indexOfFirst { it.name == exercise }
        if (index < 0 || plan.exercises.count { it.name == exercise } != 1) return data
        val newCount = active.entries.filter { it.exercise == exercise }.maxOfOrNull { it.number } ?: return data
        val rule = key(plan.title, plan.exercises, index, maxOf(plan.exercises[index].sets, newCount))
        val previous = data.permanentSetCounts.filter { it.copy(sets = rule.sets) == rule }
        val saved = rule.copy(sets = maxOf(rule.sets, previous.maxOfOrNull { it.sets } ?: 0))
        val revisedRules = data.permanentSetCounts.filterNot { it.copy(sets = rule.sets) == rule } + saved
        val plans = data.plans.map { candidate ->
            when {
                candidate == plan -> apply(listOf(saved), candidate)
                editablePlannedSets(candidate, sessions, today) &&
                    candidate.date > active.date &&
                    candidate.sessionId !in data.linkedActivities &&
                    PlannedActivityMatching.match(candidate, data) == null ->
                        apply(listOf(saved), candidate)
                else -> candidate
            }
        }
        return data.copy(plans = plans, permanentSetCounts = revisedRules)
    }
}
