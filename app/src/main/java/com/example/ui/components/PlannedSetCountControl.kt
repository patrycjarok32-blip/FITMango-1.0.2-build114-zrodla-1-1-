package com.example.ui.components

import android.os.Bundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.ImportedTrainingProgram
import com.example.viewmodel.ImportedWorkoutTemplate
import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.MAX_PLANNED_SETS

private fun setKey(programId: String, day: Int, exercise: Int) = "$programId:$day:$exercise"

/** The original library is immutable. Saveable draft overrides are scoped per program. */
internal fun setTemplateSetOverride(
    program: ImportedTrainingProgram,
    day: Int,
    exercise: Int,
    count: Int,
    previous: Bundle,
): Bundle {
    val original = program.days.getOrNull(day)?.exercises?.getOrNull(exercise) ?: return previous
    if (count !in 1..MAX_PLANNED_SETS) return previous
    return Bundle(previous).apply {
        val key = setKey(program.id, day, exercise)
        if (count == original.sets) remove(key) else putInt(key, count)
    }
}

internal fun resetTemplateSetOverrides(programId: String, previous: Bundle): Bundle =
    Bundle(previous).apply { keySet().filter { it.startsWith("$programId:") }.forEach { remove(it) } }

internal fun applyTemplateSetOverrides(
    program: ImportedTrainingProgram,
    overrides: Bundle,
): List<ImportedWorkoutTemplate> = program.days.mapIndexed { dayIndex, day ->
    day.copy(exercises = day.exercises.mapIndexed { exerciseIndex, exercise ->
        val count = overrides.getInt(setKey(program.id, dayIndex, exerciseIndex), exercise.sets)
        if (count in 1..MAX_PLANNED_SETS && count != exercise.sets) exercise.copy(sets = count) else exercise
    })
}

@Composable
internal fun PlannedSetCountControl(
    exercise: PlannedExercise,
    tag: String,
    enabled: Boolean,
    onSetCount: (Int) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { onSetCount(exercise.sets - 1) },
            enabled = enabled && exercise.sets > 1,
            modifier = Modifier.testTag("planned_set_remove_$tag")) {
            Icon(Icons.Outlined.Remove, contentDescription = "Odejmij serię: ${exercise.name}")
        }
        Text(exercise.sets.toString(), modifier = Modifier.testTag("planned_set_count_$tag"))
        IconButton(onClick = { onSetCount(exercise.sets + 1) },
            enabled = enabled && exercise.sets < MAX_PLANNED_SETS,
            modifier = Modifier.testTag("planned_set_add_$tag")) {
            Icon(Icons.Outlined.Add, contentDescription = "Dodaj serię: ${exercise.name}")
        }
    }
}
