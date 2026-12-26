package com.example.viewmodel

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** A preview only: equipment must be explicitly selected and historical records are never revised. */
internal object PersonalizedTrainingPlanner {
    enum class Place(val label: String) { HOME("Dom"), GYM("Siłownia") }
    enum class Equipment(val label: String, val gymOnly: Boolean = false) {
        DUMBBELLS("Hantle"), BANDS("Gumy"), PULLUP_BAR("Drążek"),
        CABLE("Wyciąg", true), LEG_PRESS("Suwnica", true), ROW_MACHINE("Maszyna do wiosłowania", true)
    }
    enum class Split(val label: String) {
        FULL("Całe ciało"), UPPER_LOWER("Góra / Dół"), PPL("PUSH / PULL / LEGS"), MIXED("Mieszany")
    }
    enum class Focus(val label: String) { BALANCED("Cała sylwetka"), GLUTES("Pośladki"), UPPER("Góra ciała") }

    private enum class Role { LEGS, GLUTES, PUSH, PULL, SHOULDERS, CORE, CALVES }
    private data class Option(val name: String, val role: Role, val equipment: Equipment? = null, val reps: Int = 10)
    // Explicit requirements for a conservative subset of the existing StrengthExerciseLibrary.
    // "Dom" or "Oba" in that catalogue alone does not mean that an exercise needs no equipment.
    private val catalogue = listOf(
        Option("Przysiad goblet", Role.LEGS, Equipment.DUMBBELLS),
        Option("Suwnica na nogi", Role.LEGS, Equipment.LEG_PRESS),
        Option("Zakroki", Role.LEGS), Option("Przysiad sumo", Role.LEGS),
        Option("Martwy ciąg rumuński", Role.GLUTES, Equipment.DUMBBELLS),
        Option("Odwodzenie nogi z gumą", Role.GLUTES, Equipment.BANDS, 12),
        Option("Glute bridge", Role.GLUTES, reps = 12), Option("Frog pumps", Role.GLUTES, reps = 12),
        Option("Pompki na kolanach", Role.PUSH, reps = 8), Option("Pompki", Role.PUSH, reps = 8),
        Option("Wiosłowanie hantlami", Role.PULL, Equipment.DUMBBELLS),
        Option("Wiosłowanie gumą", Role.PULL, Equipment.BANDS, 12),
        Option("Wiosłowanie na maszynie", Role.PULL, Equipment.ROW_MACHINE),
        Option("Ściąganie drążka", Role.PULL, Equipment.CABLE),
        Option("Podciąganie", Role.PULL, Equipment.PULLUP_BAR, 6),
        Option("Wyciskanie hantli", Role.SHOULDERS, Equipment.DUMBBELLS),
        Option("Unoszenie bokiem", Role.SHOULDERS, Equipment.DUMBBELLS, 12),
        Option("Dead bug", Role.CORE, reps = 10), Option("Bird dog", Role.CORE, reps = 10),
        Option("Wspięcia na palce stojąc", Role.CALVES, reps = 12)
    )
    data class Preferences(val place: Place, val equipment: Set<Equipment>, val split: Split,
                           val focus: Focus, val days: Int, val minutes: Int)
    data class Preview(val plans: List<SportPlan> = emptyList(), val notices: List<String> = emptyList())
    private enum class DayKind(val title: String) {
        FULL("Całe ciało"), UPPER("Góra"), LOWER("Dół"), PUSH("PUSH"),
        PULL("PULL"), LEGS("LEGS"), CARDIO("Spokojne cardio"), MOBILITY("Mobilność i stretching")
    }

    fun equipmentFor(place: Place) = Equipment.entries.filter { place == Place.GYM || !it.gymOnly }
    private fun available(prefs: Preferences) = catalogue.filter { option ->
        option.equipment == null ||
            (option.equipment in prefs.equipment && option.equipment in equipmentFor(prefs.place))
    }
    fun alternatives(prefs: Preferences, name: String): List<String> {
        val role = catalogue.firstOrNull { it.name == name }?.role ?: return emptyList()
        return available(prefs).filter { it.role == role && it.name != name }.map { it.name }
    }
    fun swap(prefs: Preferences, exercise: PlannedExercise, replacement: String): PlannedExercise {
        require(replacement in alternatives(prefs, exercise.name))
        return exercise.copy(name = replacement, reps = catalogue.first { it.name == replacement }.reps)
    }
    private fun offsets(days: Int): List<Int> = when (days) {
        2 -> listOf(0, 3)
        3 -> listOf(0, 2, 4)
        4 -> listOf(0, 1, 3, 5)
        5 -> listOf(0, 1, 2, 4, 5)
        else -> listOf(0, 1, 2, 3, 4, 5)
    }
    private fun dayKinds(prefs: Preferences): List<DayKind>? = when (prefs.split) {
        Split.FULL -> if (prefs.days in 2..3) List(prefs.days) { DayKind.FULL } else null
        Split.UPPER_LOWER -> if (prefs.days in listOf(2, 4, 6)) List(prefs.days) { if (it % 2 == 0) DayKind.UPPER else DayKind.LOWER } else null
        Split.PPL -> if (prefs.days in listOf(3, 6)) List(prefs.days) { listOf(DayKind.PUSH, DayKind.PULL, DayKind.LEGS)[it % 3] } else null
        Split.MIXED -> listOf(DayKind.FULL, DayKind.CARDIO, DayKind.FULL, DayKind.MOBILITY, DayKind.FULL, DayKind.CARDIO).take(prefs.days)
    }
    private fun roles(day: DayKind, focus: Focus): List<Role> = when (day) {
        DayKind.FULL -> when (focus) {
            Focus.GLUTES -> listOf(Role.GLUTES, Role.PUSH, Role.PULL, Role.LEGS, Role.GLUTES, Role.CORE, Role.SHOULDERS, Role.CALVES)
            Focus.UPPER -> listOf(Role.LEGS, Role.PUSH, Role.PULL, Role.SHOULDERS, Role.GLUTES, Role.CORE, Role.CALVES)
            Focus.BALANCED -> listOf(Role.LEGS, Role.PUSH, Role.PULL, Role.GLUTES, Role.CORE, Role.SHOULDERS, Role.CALVES)
        }
        DayKind.UPPER -> listOf(Role.PUSH, Role.PULL, Role.SHOULDERS, Role.CORE, Role.PULL, Role.PUSH)
        DayKind.LOWER, DayKind.LEGS -> if (focus == Focus.GLUTES)
            listOf(Role.GLUTES, Role.LEGS, Role.GLUTES, Role.CORE, Role.CALVES, Role.LEGS)
            else listOf(Role.LEGS, Role.GLUTES, Role.CALVES, Role.CORE, Role.LEGS, Role.GLUTES)
        DayKind.PUSH -> listOf(Role.PUSH, Role.SHOULDERS, Role.CORE, Role.PUSH, Role.SHOULDERS)
        DayKind.PULL -> listOf(Role.PULL, Role.CORE, Role.PULL, Role.PULL)
        else -> emptyList()
    }
    private fun exercises(day: DayKind, prefs: Preferences, rotation: Int): List<PlannedExercise> {
        // Keep the new sessions modest; changing preferences never increases existing plan volume.
        val maxExercises = when (prefs.minutes) { 20 -> 3; 30 -> 4; 45 -> 5; else -> 6 }
        val choices = available(prefs)
        val selected = mutableListOf<Option>()
        for (role in roles(day, prefs.focus)) {
            if (selected.size >= maxExercises) break
            val candidates = choices.filter { it.role == role }.let { all ->
                // Use chosen equipment where possible, otherwise bodyweight alternatives.
                val loaded = all.filter { it.equipment != null && it !in selected }
                if (loaded.isNotEmpty()) loaded else all.filterNot { it in selected }
            }
            if (candidates.isNotEmpty()) selected += candidates[(rotation % candidates.size)]
        }
        return selected.map { PlannedExercise(it.name, 2, it.reps, 90) }
    }

    fun occupiedDates(data: SportsData, workouts: List<WorkoutSession>): Set<String> =
        (data.plans.map { it.date } + data.sets.map { it.date } + workouts.map { it.date } +
            data.history.mapNotNull { item ->
                runCatching { Instant.parse(item.start).atZone(ZoneId.systemDefault()).toLocalDate().toString() }.getOrNull()
            }).toSet()

    fun suggest(start: LocalDate, prefs: Preferences, data: SportsData, workouts: List<WorkoutSession>): Preview {
        require(prefs.days in 2..6 && prefs.minutes in listOf(20, 30, 45, 60))
        val kinds = dayKinds(prefs) ?: return Preview(notices = listOf(
            when (prefs.split) {
                Split.FULL -> "Całe ciało: wybierz 2 lub 3 dni."
                Split.UPPER_LOWER -> "Góra / Dół: wybierz 2, 4 lub 6 dni."
                Split.PPL -> "PUSH / PULL / LEGS: wybierz 3 lub 6 dni."
                Split.MIXED -> "Zmień liczbę dni."
            }))
        val notices = mutableListOf<String>()
        if (available(prefs).none { it.role == Role.PULL }) {
            if (prefs.split == Split.PPL) return Preview(notices = listOf(
                "Do dnia PULL wybierz dostępny sprzęt do przyciągania, np. hantle, gumę lub drążek."))
            notices += "Brak wybranego sprzętu do ruchów przyciągania — propozycja nie obejmuje bezpośredniego treningu pleców."
        }
        val occupied = occupiedDates(data, workouts)
        val dates = offsets(prefs.days).map { start.plusDays(it.toLong()).toString() }
        val place = if (prefs.place == Place.HOME) "dom" else "siłownia"
        val plans = dates.zip(kinds).mapIndexedNotNull { index, (date, kind) ->
            if (date in occupied) null else when (kind) {
                DayKind.CARDIO -> SportPlan(date, kind.title, false, category = "Cardio", targetMinutes = minOf(30, prefs.minutes))
                DayKind.MOBILITY -> SportPlan(date, kind.title, false, category = "Mobilność i stretching", targetMinutes = minOf(20, prefs.minutes))
                else -> {
                    val planned = SportPlan(date, "${kind.title} — $place • Mango", false, exercises(kind, prefs, index),
                        category = "Siłowy", targetMinutes = prefs.minutes)
                    PermanentSetCounts.apply(data.permanentSetCounts, planned).takeIf { it.exercises.isNotEmpty() }
                }
            }
        }
        if (plans.size != prefs.days) notices += "Pominięto zajęte dni. Masz już zapisany plan albo aktywność — niczego nie zmieniamy."
        return Preview(plans, notices)
    }

    /** Revalidate at save time, including sessions imported since the preview was shown. */
    fun apply(data: SportsData, workouts: List<WorkoutSession>, plans: List<SportPlan>, today: LocalDate): SportsData {
        require(plans.size in 1..7 && plans.map { it.date }.distinct().size == plans.size)
        val occupied = occupiedDates(data, workouts)
        require(plans.all { LocalDate.parse(it.date) >= today && it.date !in occupied }) {
            "Plan lub aktywność pojawiły się w wybranym dniu. Odśwież propozycję przed zapisem."
        }
        require(plans.all { !it.rest && it.title.isNotBlank() &&
            it.category in setOf("Siłowy", "Cardio", "Mobilność i stretching") &&
            (it.category != "Siłowy" || it.exercises.isNotEmpty()) &&
            it.exercises.all { exercise -> exercise.name.isNotBlank() && exercise.sets in 1..MAX_PLANNED_SETS &&
                exercise.reps in 1..100 && exercise.restSeconds in 0..600 } &&
            it.exercises.map { exercise -> exercise.name }.distinct().size == it.exercises.size })
        return data.copy(plans = data.plans + plans.map { it.copy(sessionId = UUID.randomUUID().toString()) })
    }
}
