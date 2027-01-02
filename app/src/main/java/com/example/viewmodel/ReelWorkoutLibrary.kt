package com.example.viewmodel

import java.time.LocalDate
import java.util.UUID

/** A reviewed, reusable instruction snapshot, independent of calendar plans and measured sessions. */
data class ReelWorkoutTemplate(
    val id: String, val title: String, val category: String, val minutes: Int?,
    val description: String, val exercises: List<PlannedExercise> = emptyList()
)

internal object ReelWorkoutLibrary {
    private const val MAX_ITEMS = 5000
    fun kind(template: ReelWorkoutTemplate): InstagramWorkoutImport.Kind? = when {
        template.description.startsWith("${InstagramTreadmillImport.marker}\n") &&
            InstagramTreadmillImport.fromPlan(toPlan(template, LocalDate.of(2000, 1, 1), template.id)) != null &&
            template.exercises.isEmpty() -> InstagramWorkoutImport.Kind.TREADMILL
        template.description.lineSequence().firstOrNull() == InstagramWorkoutImport.strengthMarker &&
            template.category == InstagramWorkoutImport.Kind.STRENGTH.category && template.exercises.isNotEmpty() &&
            template.minutes == null -> InstagramWorkoutImport.Kind.STRENGTH
        template.description.startsWith("${InstagramWorkoutImport.timedMarker}\n") && template.exercises.isEmpty() ->
            listOf(InstagramWorkoutImport.Kind.CARDIO, InstagramWorkoutImport.Kind.MOBILITY).firstOrNull { it.category == template.category }
        else -> null
    }

    private fun valid(template: ReelWorkoutTemplate): Boolean =
        template.id.length in 1..120 && template.title.isNotBlank() && template.title.length <= 120 &&
            template.description.length <= 1000 && (template.minutes == null || template.minutes in 1..180) &&
            template.exercises.size <= 30 && template.exercises.all {
                it.name.length in 1..120 && it.sets in 1..12 && it.reps in 1..100 && it.restSeconds in 10..3600
            } && kind(template) != null

    fun validate(items: List<ReelWorkoutTemplate>) {
        require(items.size <= MAX_ITEMS && items.map { it.id }.distinct().size == items.size &&
            items.all(::valid)) { "Nieprawidłowa biblioteka schematów." }
    }
    private fun signature(t: ReelWorkoutTemplate) = t.copy(id = "", title = "")

    /** Old backups and the first update recover all actual saved reel plans, not unrelated workouts.
     * Run only when the library field is absent; an explicitly emptied library stays empty. */
    fun fromOldPlans(plans: List<SportPlan>): List<ReelWorkoutTemplate> =
        plans.asReversed().asSequence().filterNot { it.rest }.mapNotNull { p ->
            ReelWorkoutTemplate(UUID.nameUUIDFromBytes(("reel-library:" + p.sessionId + ":" + p.category + ":" + p.targetMinutes + ":" + p.description + ":" +
                p.exercises.toString()).toByteArray(Charsets.UTF_8)).toString(),
                p.title, p.category, p.targetMinutes, p.description, p.exercises).takeIf(::valid)
        }.distinctBy(::signature).take(MAX_ITEMS).toList()

    fun save(data: SportsData, draft: InstagramWorkoutImport.Draft): SportsData {
        val template = ReelWorkoutTemplate(UUID.randomUUID().toString(), draft.title.trim(), draft.category,
            draft.minutes, draft.description, draft.exercises)
        require(valid(template)) { "Nieprawidłowy schemat." }
        if (data.reelLibrary.any { signature(it) == signature(template) }) return data
        require(data.reelLibrary.size < MAX_ITEMS) { "Biblioteka jest pełna." }
        return data.copy(reelLibrary = listOf(template) + data.reelLibrary)
    }

    fun rename(data: SportsData, id: String, title: String): SportsData {
        require(title.trim().length in 1..120 && data.reelLibrary.any { it.id == id })
        return data.copy(reelLibrary = data.reelLibrary.map { if (it.id == id) it.copy(title = title.trim()) else it })
    }
    fun remove(data: SportsData, id: String): SportsData =
        data.copy(reelLibrary = data.reelLibrary.filterNot { it.id == id })

    private fun toPlan(t: ReelWorkoutTemplate, date: LocalDate, sessionId: String) =
        SportPlan(date.toString(), t.title, false, t.exercises, t.category, t.description,
            targetMinutes = t.minutes, sessionId = sessionId)

    /** Explicitly select a template for the chosen day. Reuse an identical uncompleted
     * scheduled plan (e.g. imported earlier today); never overwrite a completed or unrelated plan. */
    fun use(data: SportsData, id: String, date: LocalDate, workouts: List<WorkoutSession> = emptyList()): Pair<SportsData, SportPlan> {
        val template = data.reelLibrary.firstOrNull { it.id == id } ?: error("Nie znaleziono schematu w bibliotece.")
        val existing = data.plans.firstOrNull { p ->
            !p.rest && p.date == date.toString() && p.sessionId.isNotBlank() &&
                p.category == template.category && p.description == template.description &&
                p.targetMinutes == template.minutes && p.exercises == template.exercises &&
                p.sessionId !in data.linkedActivities &&
                workouts.none { it.plannedSessionId == p.sessionId }
        }
        if (existing != null) return data to existing
        val plan = toPlan(template, date, UUID.randomUUID().toString())
        return data.copy(plans = data.plans + plan) to plan
    }
}
