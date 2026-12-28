package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.UserProfileEntity
import com.example.viewmodel.EffectsGoalJourneySupport
import com.example.viewmodel.EffectsReviewStep
import java.util.Locale

@Composable
internal fun EffectsGoalJourney(journey: EffectsGoalJourneySupport.Journey, profile: UserProfileEntity?,
    busy: Boolean, onTarget: (Double?) -> Unit, onCheckpoint: (EffectsReviewStep) -> Unit,
    onProfile: () -> Unit) {
    var edit by rememberSaveable { mutableStateOf(false) }
    var input by rememberSaveable { mutableStateOf("") }
    LaunchedEffect(journey.target) {
        input = journey.target?.let { String.format(Locale.forLanguageTag("pl-PL"), "%.1f", it) }.orEmpty()
        edit = false
    }
    if (journey.paused) return
    Text("Plan celu • ${journey.stage ?: "nieustawiony"}", style = MaterialTheme.typography.titleSmall)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(journey.target?.let { "Cel wagi: ${kg(it)}" } ?: "Cel wagi nieustawiony",
            style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f).testTag("effects_target_weight"))
        TextButton(onClick = { edit = !edit }, enabled = !busy, modifier = Modifier.testTag("effects_target_edit")) {
            Text(if (edit) "Zamknij" else if (journey.target == null) "Ustaw" else "Zmień")
        }
    }
    if (edit) {
        val number = input.replace(',', '.').toDoubleOrNull()
        val valid = number != null && EffectsGoalJourneySupport.validTarget(number, profile)
        OutlinedTextField(input, { input = it.take(7) }, singleLine = true, label = { Text("Docelowa waga (kg)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            isError = input.isNotBlank() && !valid, modifier = Modifier.fillMaxWidth().testTag("effects_target_input"))
        if (input.isNotBlank() && !valid) Text("Ustaw prawidłowy cel dla dorosłej osoby (BMI ≥ 18,5) i sprawdź wzrost w Profilu.", style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(enabled = valid && !busy, onClick = { number?.let(onTarget) },
                modifier = Modifier.testTag("effects_target_save")) { Text("Zapisz cel") }
            if (journey.target != null) TextButton(enabled = !busy, onClick = { onTarget(null) }) { Text("Usuń cel") }
        }
    }
    if (journey.target != null && journey.targetValid) {
        if (journey.actualMean != null) {
            Text(buildString {
                append("Średnia ostatniego tygodnia: ${kg(journey.actualMean)}")
                journey.trend?.let { append(" • trend ${String.format(Locale.forLanguageTag("pl-PL"), "%+.2f", it)} kg/tydz.") }
            }, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_goal_trend"))
        } else Text("Porównanie z celem po zebraniu porównywalnych ważeń w tym etapie.", style = MaterialTheme.typography.bodySmall)
    }
    Text(journey.reviewStatus, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("effects_review_status"))
    if (journey.reviewReady && journey.step != null) TextButton(enabled = !busy, onClick = { onCheckpoint(journey.step) },
        modifier = Modifier.testTag("effects_review_save")) { Text("Zapisz krok na 4 tygodnie") }
    if (journey.nearTarget || !journey.targetValid) TextButton(onClick = onProfile) { Text("Sprawdź cel i etap w Profilu") }
    Text("Bez daty osiągnięcia wagi i bez automatycznej zmiany kalorii lub treningu.", style = MaterialTheme.typography.labelSmall)
}
private fun kg(value: Double) = String.format(Locale.forLanguageTag("pl-PL"), "%.1f kg", value)
