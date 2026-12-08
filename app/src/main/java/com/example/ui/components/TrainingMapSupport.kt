package com.example.ui.components

import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import java.text.Normalizer
import java.util.Locale

internal enum class TrainingMapGroup(val label: String) {
    CHEST("Klatka"), BACK("Plecy"), SHOULDERS("Barki"), BICEPS("Biceps"),
    TRICEPS("Triceps"), CORE("Brzuch i tułów"), THIGHS("Uda"), GLUTES("Pośladki"),
    CALVES("Łydki"), ARMS("Ramiona"), WHOLE_BODY("Całe ciało"), UNKNOWN("Bez przypisanej partii"),
}

internal object TrainingMapSupport {
    private fun key(label: String): String =
        Normalizer.normalize(label.lowercase(Locale.ROOT).replace('ł', 'l'), Normalizer.Form.NFD)
            .replace(Regex("\\p{M}+"), "").replace(Regex("[^a-z0-9]+"), " ").trim()

    // Use only the app's existing exercise category; it isn't a measurement of activation.
    private val categories = StrengthExerciseLibrary.exercises.associate { key(it.name) to it.group }
    private fun groupFor(name: String): TrainingMapGroup = when (categories[key(name)]) {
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
        "Ramiona" -> when (key(name)) {
            "uginanie na biceps" -> TrainingMapGroup.BICEPS
            "prostowanie na triceps" -> TrainingMapGroup.TRICEPS
            else -> TrainingMapGroup.ARMS
        }
        else -> TrainingMapGroup.UNKNOWN
    }

    fun entries(session: WorkoutSession): Map<TrainingMapGroup, List<WorkoutEntry>> {
        if (session.ended <= 0L) return emptyMap()
        return session.entries.filter { it.done }.groupBy { groupFor(it.exercise) }.toSortedMap()
    }

    fun sessions(history: List<WorkoutSession>): List<WorkoutSession> = history.asSequence()
        .filter { it.ended > 0L && it.entries.any(WorkoutEntry::done) }
        .sortedByDescending { it.ended }
        .toList()
}
