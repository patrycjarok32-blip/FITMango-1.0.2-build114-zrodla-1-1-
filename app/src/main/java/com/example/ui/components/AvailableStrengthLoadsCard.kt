package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.AvailableStrengthLoads
import com.example.viewmodel.StrengthLoadProgression

/** Compact opt-in editing; saves equipment availability only, never changes an exercise or set. */
@Composable
internal fun AvailableStrengthLoadsCard(exercise: String, loads: List<Double>, busy: Boolean,
                                        onSave: (String, List<Double>, () -> Unit) -> Unit) {
    var open by rememberSaveable(exercise) { mutableStateOf(false) }
    var raw by rememberSaveable(exercise) { mutableStateOf("") }
    TextButton(onClick = {
        raw = loads.joinToString("; ") { StrengthLoadProgression.kg(it) }
        open = true
    }, enabled = !busy, modifier = Modifier.testTag("strength_available_loads_open")) {
        Text(if (loads.isEmpty()) "Dostępne ciężary" else "Dostępne ciężary • ${loads.size} wartości")
    }
    if (!open) return
    val parsed = remember(raw) { AvailableStrengthLoads.parse(raw) }
    AlertDialog(
        onDismissRequest = { if (!busy) open = false },
        title = { Text("Dostępne ciężary") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(exercise, style = MaterialTheme.typography.titleSmall)
                Text("Wpisz tylko ciężary, które rzeczywiście masz, w kg tak jak zapisujesz serię. Oddziel średnikiem lub spacją.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(
                    value = raw, onValueChange = { raw = it.take(1600) },
                    enabled = !busy, isError = parsed == null,
                    label = { Text("Ciężary w kg") },
                    placeholder = { Text("np. 2,5; 5; 7,5") },
                    supportingText = { Text(if (parsed == null) "Sprawdź wartości, użyj średnika lub spacji."
                        else "Pusta lista wyłącza filtrowanie sugestii.") },
                    modifier = Modifier.fillMaxWidth().testTag("strength_available_loads_input"),
                )
                Text("To ustawienie ogranicza sugestie Mango. Nie zmienia planu ani zapisanego ciężaru.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = {
                if (parsed != null) {
                    onSave(exercise, parsed) { open = false }
                }
            }, enabled = !busy && parsed != null,
                modifier = Modifier.testTag("strength_available_loads_save")) { Text("Zapisz") }
        },
        dismissButton = {
            TextButton(onClick = { open = false }, enabled = !busy) { Text("Anuluj") }
        }
    )
}
