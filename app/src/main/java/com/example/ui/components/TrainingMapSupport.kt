package com.example.ui.components

import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.SportSet
import com.example.viewmodel.WorkoutCompletionSupport
import java.time.LocalDate
import com.example.viewmodel.WorkoutSession
import java.text.Normalizer
import java.util.Locale

internal enum class TrainingMapGroup(val label: String) {
    CHEST("Klatka"), BACK("Plecy"), SHOULDERS("Barki"), BICEPS("Biceps"),
    TRICEPS("Triceps"), CORE("Brzuch i tułów"), THIGHS("Uda"), GLUTES("Pośladki"),
    CALVES("Łydki"), ARMS("Ramiona"), WHOLE_BODY("Całe ciało"), UNKNOWN("Bez przypisanej partii"),
}

internal data class WeeklyTrainingGroup(val group: TrainingMapGroup, val sets: Int, val volumeKg: Double?)

internal object TrainingMapSupport {
    private val marks = Regex("\\p{M}+")
    private val separators = Regex("[^a-z0-9]+")
    private val repetitionQualifier = Regex(" (?:na strone|na noge|\\d+ sekund)$")

    private fun key(label: String): String =
        Normalizer.normalize(label.lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
            .replace(marks, "").replace(separators, " ").trim()

    private fun exerciseKey(label: String): String = key(label).replace(repetitionQualifier, "")

    // Prefer the built-in library's own category where it exists.
    private val categories = StrengthExerciseLibrary.exercises.associate { exerciseKey(it.name) to it.group }
    // Imported templates keep their original exercise names in saved sets. Map known variants
    // explicitly rather than guessing from substrings like "wyciskanie" or the workout title.
    private val importedGroups = buildMap<String, TrainingMapGroup> {
        fun names(group: TrainingMapGroup, vararg variants: String) =
            variants.forEach { put(exerciseKey(it), group) }

        names(TrainingMapGroup.GLUTES, "Wyprost biodra", "Martwy ciąg na prostych nogach",
            "Odwodzenie z mini band", "Hip thrust jednonóż", "Side lying z gumą",
            "Odwodzenie nogi w bok na wyciągu", "Hip thrust ze sztangą", "Martwy ciąg jednonóż", "Kick back")
        names(TrainingMapGroup.THIGHS, "Goblet squat", "Box squat", "Uginanie ud na maszynie leżąc",
            "Przeskoki do przysiadu z gumą", "Zakroki z podwyższenia", "Przywodzenie nogi z gumą power band")
        names(TrainingMapGroup.CORE, "Spięcia brzucha", "Allahy", "Spięcia brzucha na wydłużonej dźwigni")
        names(TrainingMapGroup.CHEST, "Floor press", "Wyciskanie sztangi na ławce poziomej",
            "Wyciskanie hantli na skosie dodatnim")
        names(TrainingMapGroup.SHOULDERS, "Unoszenie hantli nad głowę", "Wznosy hantli bokiem",
            "Unoszenie sztangi do klatki", "OHP", "Wznosy hantli na boki + w górę", "Facepull z gumą")
        names(TrainingMapGroup.TRICEPS, "Prostowanie przedramion w opadzie", "Prostowanie przedramion zza głowy")
        names(TrainingMapGroup.BICEPS, "Uginanie hantli młotkowo", "Uginanie z supinacją")
        names(TrainingMapGroup.BACK, "Wiosłowanie w opadzie tułowia", "Podciąganie nachwytem z gumą",
            "Wiosłowanie hantlami w leżeniu na ławce", "Gorilla row", "Ściąganie drążka do klatki wąsko",
            "Wyprosty tułowia na ławce rzymskiej")
    }

    internal fun groupFor(label: String): TrainingMapGroup {
        val name = exerciseKey(label)
        return when (categories[name]) {
            "Klatka" -> TrainingMapGroup.CHEST
            "Plecy" -> TrainingMapGroup.BACK
            "Barki" -> TrainingMapGroup.SHOULDERS
            "Biceps" -> TrainingMapGroup.BICEPS
            "Triceps" -> TrainingMapGroup.TRICEPS
            "Core" -> TrainingMapGroup.CORE
            "Nogi" -> TrainingMapGroup.THIGHS
            "Pośladki" -> TrainingMapGroup.GLUTES
            "Łydki" -> TrainingMapGroup.CALVES
            "Full Body" -> TrainingMapGroup.WHOLE_BODY
            "Ramiona" -> when (name) {
                "uginanie na biceps" -> TrainingMapGroup.BICEPS
                "prostowanie na triceps" -> TrainingMapGroup.TRICEPS
                else -> TrainingMapGroup.ARMS
            }
            else -> importedGroups[name] ?: TrainingMapGroup.UNKNOWN
        }
    }

    fun entries(session: WorkoutSession): Map<TrainingMapGroup, List<WorkoutEntry>> {
        if (session.ended <= 0L) return emptyMap()
        return session.entries.filter { it.done }.groupBy { groupFor(it.exercise) }.toSortedMap()
    }

    /** The completed strength journal is the one source here: do not also add local
     * sessions or imported Health Connect workouts, which may describe the same training. */
    fun weeklySets(sets: List<SportSet>, today: LocalDate): List<SportSet> {
        val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
        return sets.filter { set ->
            runCatching { LocalDate.parse(set.date) }.getOrNull()?.let { it in monday..today } == true &&
                set.exercise.isNotBlank() && set.reps in 1..1000 && set.kg.isFinite() && set.kg >= 0.0
        }.distinctBy { it.id }
    }

    fun weeklyGroups(sets: List<SportSet>): List<WeeklyTrainingGroup> =
        sets.distinctBy { it.id }.groupBy { groupFor(it.exercise) }.map { (group, rows) ->
            val volume = WorkoutCompletionSupport.volume(rows.map { set ->
                WorkoutEntry(set.exercise, 1, set.reps, set.kg, true)
            })
            WeeklyTrainingGroup(group, rows.size, volume)
        }.sortedWith(compareByDescending<WeeklyTrainingGroup> { it.sets }.thenBy { it.group.ordinal })

    fun sessions(history: List<WorkoutSession>): List<WorkoutSession> = history.asSequence()
        .filter { it.ended > 0L && it.entries.any(WorkoutEntry::done) }
        .sortedByDescending { it.ended }
        .toList()
}
