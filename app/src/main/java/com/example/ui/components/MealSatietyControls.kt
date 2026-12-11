package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.SatietyBand
import com.example.viewmodel.SatietySummary

@Composable
internal fun MealSatietyDialog(
    mealTitle: String,
    current: SatietyBand?,
    saving: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onSave: (SatietyBand?) -> Unit,
) {
    var picked by rememberSaveable(mealTitle, current) { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = { Text("Po jakim czasie wrócił głód?") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(mealTitle, style = MaterialTheme.typography.titleSmall)
                Text("Policz od końca posiłku. Jeśli głód jeszcze nie wrócił lub po drodze coś zjadłaś, zostaw wpis pusty.")
                SatietyBand.entries.forEach { band ->
                    FilterChip(
                        modifier = Modifier.fillMaxWidth().testTag("satiety_band_" + band.name),
                        selected = band == picked,
                        enabled = !saving,
                        onClick = { picked = band },
                        label = { Text(band.label) },
                    )
                }
                if (current != null) {
                    TextButton(enabled = !saving, onClick = { onSave(null) }) { Text("Usuń obserwację") }
                }
                if (error != null) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                modifier = Modifier.testTag("satiety_save"),
                enabled = !saving && picked != null,
                onClick = { picked?.let { onSave(it) } },
            ) { Text(if (saving) "Zapisuję…" else "Zapisz") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Anuluj") } },
    )
}

@Composable
internal fun MealSatietyHint(summary: SatietySummary, modifier: Modifier = Modifier) {
    if (summary.count == 0) return
    val line = when {
        summary.typical != null -> "Podobna porcja: zwykle ${summary.typical.label.lowercase()} do powrotu głodu."
        summary.count < 3 && summary.last != null -> "Ostatnio: ${summary.last.label.lowercase()} do powrotu głodu."
        else -> "Czas sytości po tej porcji był różny."
    }
    Column(modifier.testTag("satiety_hint"), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(line, style = MaterialTheme.typography.bodyMedium)
        Text("Twoje obserwacje: ${summary.count}. To nie prognoza.", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
internal fun MealSatietyEstimateLine(estimate: MealSatietyEstimate?, modifier: Modifier = Modifier) {
    Column(modifier.testTag("automatic_meal_satiety"), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            if (estimate != null) "Szacowana sytość: ${estimate.range}"
            else "Czas sytości: nie można oszacować z danych tej porcji.",
            style = MaterialTheme.typography.labelLarge,
        )
        if (estimate != null) {
            Text(
                "Dla tej porcji: ${estimate.calories} kcal · ${estimate.proteinGrams} g białka.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                "Od końca posiłku. Głód może wrócić wcześniej lub później.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
