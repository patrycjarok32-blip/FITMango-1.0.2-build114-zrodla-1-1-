package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/** Calendar planning only; completed activities are imported from Health Connect. */
@Composable
internal fun SportPlanSessionForm(workoutDate: String, busy: Boolean, onClose: () -> Unit,
    onSave: (String, String, String, Int?, Double?, String) -> Unit) {
    Column(Modifier.fillMaxWidth().testTag("sport_plan_session_form"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Zaplanuj sesję • $workoutDate", style = MaterialTheme.typography.titleMedium)
        Text("To tylko plan. Wykonana aktywność pojawi się z zegarka po synchronizacji.", style = MaterialTheme.typography.bodySmall)
        TextButton(enabled = !busy, onClick = onClose) { Text("Zamknij") }
        var extraCategory by rememberSaveable(workoutDate) { mutableStateOf("Cardio") }
        var extraTitle by rememberSaveable(workoutDate) { mutableStateOf("Long Run") }
        var extraMinutes by rememberSaveable(workoutDate) { mutableStateOf("60") }
        var extraDistance by rememberSaveable(workoutDate) { mutableStateOf("9") }
        var extraDescription by rememberSaveable(workoutDate) { mutableStateOf("") }
        Text("Rodzaj aktywności", style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("Siłowy", "Cardio", "Wzmacnianie", "Mobilność i stretching", "Inna aktywność")) { kind ->
                FilterChip(selected = extraCategory == kind, enabled = !busy, onClick = { extraCategory = kind },
                    label = { Text(kind) })
            }
        }
        Text("Gotowe propozycje", style = MaterialTheme.typography.titleSmall)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(listOf("Long Run", "Easy Run", "Interwały", "HIIT", "Full Body",
                "Core", "Stretching", "Mobilność", "PULL", "PUSH", "LEGS")) { name ->
                AssistChip(enabled = !busy, onClick = {
                    extraTitle = name
                    extraCategory = when (name) {
                        "Long Run", "Easy Run", "Interwały", "HIIT" -> "Cardio"
                        "Stretching", "Mobilność" -> "Mobilność i stretching"
                        "Core", "Full Body" -> "Wzmacnianie"
                        else -> "Siłowy"
                    }
                    extraMinutes = when (name) {
                        "Long Run" -> "60"
                        "Stretching", "Mobilność" -> "20"
                        else -> "30"
                    }
                    extraDistance = when (name) {
                        "Long Run" -> "9"
                        "Easy Run" -> "4"
                        else -> ""
                    }
                }, label = { Text(name) })
            }
        }
        OutlinedTextField(value = extraTitle, onValueChange = { extraTitle = it.take(120) },
            enabled = !busy, label = { Text("Nazwa sesji") }, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = extraMinutes, onValueChange = { extraMinutes = it },
            enabled = !busy, label = { Text("Czas (minuty)") }, modifier = Modifier.fillMaxWidth())
        if (extraCategory == "Cardio") {
            OutlinedTextField(value = extraDistance, onValueChange = { extraDistance = it },
                enabled = !busy, label = { Text("Dystans (km, opcjonalnie)") }, modifier = Modifier.fillMaxWidth())
        }
        OutlinedTextField(value = extraDescription, onValueChange = { extraDescription = it.take(1000) },
            enabled = !busy, label = { Text("Opis (opcjonalnie)") }, modifier = Modifier.fillMaxWidth())
        val mins = extraMinutes.toIntOrNull()
        val km = if (extraCategory == "Cardio") extraDistance.replace(',', '.').toDoubleOrNull() else null
        val validExtra = extraTitle.isNotBlank() && (mins == null && extraMinutes.isBlank() || mins != null && mins in 1..1440) &&
            (extraCategory != "Cardio" || extraDistance.isBlank() || km != null && km.isFinite() && km > 0 && km <= 1000)
        Button(enabled = validExtra && !busy, onClick = {
            onSave(workoutDate, extraTitle, extraCategory, mins, km, extraDescription)
        }, modifier = Modifier.testTag("sport_plan_session_save")) { Text("Zapisz w planie") }
    }
}
