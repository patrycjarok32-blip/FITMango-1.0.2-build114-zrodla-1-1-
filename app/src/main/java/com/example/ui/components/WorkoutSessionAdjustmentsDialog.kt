package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSessionAdjustments
import com.example.viewmodel.WorkoutSessionEdit

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WorkoutSessionAdjustmentsDialog(
    session: WorkoutSession,
    busy: Boolean,
    onDismiss: () -> Unit,
    onAdjust: (String, WorkoutSessionEdit, () -> Unit) -> Unit,
) {
    val pending = session.entries.filterNot { it.done }.map { it.exercise }.distinct()
    var confirmSkip by remember(session.id) { mutableStateOf<String?>(null) }
    if (confirmSkip != null) {
        val exercise = confirmSkip.orEmpty()
        AlertDialog(
            onDismissRequest = { if (!busy) confirmSkip = null },
            title = { Text("Pominąć pozostałe serie?") },
            text = { Text("Ćwiczenie: $exercise. Zapisane serie pozostaną w historii, a przyszły plan nie zmieni się.") },
            confirmButton = {
                TextButton(
                    enabled = !busy && WorkoutSessionAdjustments.canApply(session, exercise, WorkoutSessionEdit.SKIP_PENDING),
                    onClick = { onAdjust(exercise, WorkoutSessionEdit.SKIP_PENDING) { confirmSkip = null } },
                    modifier = Modifier.testTag("workout_confirm_skip"),
                ) { Text("Pomiń dziś") }
            },
            dismissButton = { TextButton(onClick = { confirmSkip = null }, enabled = !busy) { Text("Anuluj") } },
        )
    } else AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        title = { Text("Dostosuj bieżący trening") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Zmiany tylko na dziś. Zapisane serie i kolejne treningi pozostaną bez zmian.",
                    style = MaterialTheme.typography.bodySmall)
                if (pending.isEmpty()) Text("Nie ma już serii do zmiany.")
                LazyColumn(Modifier.heightIn(max = 360.dp).testTag("workout_adjustment_list"),
                    verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    items(pending, key = { it }) { exercise ->
                        val index = pending.indexOf(exercise)
                        val count = session.entries.count { it.exercise == exercise && !it.done }
                        val completed = session.entries.count { it.exercise == exercise && it.done }
                        OutlinedCard(Modifier.fillMaxWidth()) {
                            Column(Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(exercise, style = MaterialTheme.typography.titleSmall)
                                Text("$completed zapisanych • $count pozostałych", style = MaterialTheme.typography.bodySmall)
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                    listOf(
                                        WorkoutSessionEdit.MOVE_EARLIER to "↑ Wcześniej",
                                        WorkoutSessionEdit.MOVE_LATER to "↓ Później",
                                        WorkoutSessionEdit.REMOVE_LAST_PENDING to "− Seria",
                                    ).forEach { (edit, label) ->
                                        TextButton(
                                            enabled = !busy && WorkoutSessionAdjustments.canApply(session, exercise, edit),
                                            onClick = { onAdjust(exercise, edit) {} },
                                            modifier = Modifier.testTag("workout_adjust_${edit.name}_$index")
                                                .semantics { contentDescription = "$label: $exercise" },
                                        ) { Text(label) }
                                    }
                                    TextButton(
                                        enabled = !busy && WorkoutSessionAdjustments.canApply(session, exercise, WorkoutSessionEdit.SKIP_PENDING),
                                        onClick = { confirmSkip = exercise },
                                        modifier = Modifier.testTag("workout_adjust_SKIP_PENDING_$index"),
                                    ) { Text("Pomiń pozostałe") }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Gotowe") } },
    )
}
