package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MealQuickRepairSheet(
    detail: MealDetailPresentation, catalog: List<RecipeIngredientEntity>, isCurrent: Boolean,
    savePicks: (List<MealRepairPick>, (Boolean, String?) -> Unit) -> Unit,
    staged: List<MealRepairPick>, stageError: String? = null,
    onDatabase: ((MealRepairRow) -> Unit)?, onLabel: (MealRepairRow) -> Unit,
    onRemoveStaged: (MealRepairRow) -> Unit, onClose: () -> Unit,
    visible: Boolean = true, onSaved: () -> Unit = {},
) {
    // Show the missing ingredients right away. Search the full recipe library once, off the UI thread.
    val initial = remember(detail) { MealRepairSupport.build(detail, MealRepairSupport.Catalog(emptyMap(), emptyMap())) }
    var matching by remember(detail) { mutableStateOf(true) }
    var rows by remember(detail) { mutableStateOf(initial) }
    val amounts = remember { mutableStateMapOf<String, String>() }
    val skipped = remember { mutableStateMapOf<String, Boolean>() }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(detail) {
        rows = withContext(Dispatchers.Default) { MealRepairSupport.build(detail, catalog) }
        matching = false
    }
    if (!visible) return
    val manual = staged.associateBy { it.row.ingredient.originalIngredientName }
    val picks = rows.mapNotNull { row ->
        val key = row.ingredient.originalIngredientName
        manual[key] ?: row.proposed(amounts[key].orEmpty(), skipped[key] != true && !matching)
    }
    MangoEditSheet(
        onDismissRequest = { if (!saving) onClose() }, dismissEnabled = !saving,
        title = { Text("Uzupełnij ten posiłek") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Uzupełnij kilka składników, potem zapisz je razem. Zmienisz tylko ten posiłek.")
                if (picks.isNotEmpty()) Text("Gotowe do zapisu: ${picks.size}", style = MaterialTheme.typography.titleSmall)
                if (!isCurrent && !saving) Text("Posiłek zmienił się w tle. Zamknij i otwórz uzupełnianie ponownie.")
                (error ?: stageError)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (matching) Text("Szukam podpowiedzi. Możesz już uzupełniać składniki.", style = MaterialTheme.typography.bodySmall)
                if (rows.isEmpty() && isCurrent) Text(if (detail.missing.isEmpty()) "Wszystkie braki uzupełnione."
                    else "Pozostałe składniki uzupełnij w szczegółach posiłku.")
                if (rows.isNotEmpty()) Text("Brakujące składniki: ${rows.size}", style = MaterialTheme.typography.bodySmall)
                rows.forEach { row ->
                    val key = row.ingredient.originalIngredientName
                    Text(row.ingredient.ingredientName, style = MaterialTheme.typography.titleSmall)
                    val stagedPick = manual[key]
                    if (stagedPick != null) {
                        Text("Do zapisu: ${stagedPick.candidate.name} · ${MealPlannerSupport.formatQuantityNumber(stagedPick.quantity)} ${stagedPick.row.unit}",
                            style = MaterialTheme.typography.bodySmall)
                        TextButton(enabled = !saving && isCurrent, onClick = { onRemoveStaged(row) }) { Text("Cofnij wybór") }
                        return@forEach
                    }
                    row.suggestion?.takeUnless { matching }?.let { candidate ->
                        val values = listOfNotNull(candidate.caloriesPer100g?.let { "$it kcal" },
                            candidate.proteinPer100g?.let { "B $it g" }, candidate.carbsPer100g?.let { "W $it g" },
                            candidate.fatPer100g?.let { "T $it g" }).joinToString(" · ")
                        Row {
                            Checkbox(checked = skipped[key] != true, enabled = !saving && isCurrent,
                                onCheckedChange = { skipped[key] = !it })
                            Column {
                                Text(if (row.suggestionIsReference) "Wartości orientacyjne · USDA" else "Dane z zapisanej bazy")
                                Text("$values / 100 ${row.unit}", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                    if (row.missingNutrition) {
                        if (!matching && row.suggestion == null) Text("Brak pewnego dopasowania", style = MaterialTheme.typography.bodySmall)
                        Row {
                            if (onDatabase != null) TextButton(enabled = isCurrent && !saving, onClick = { onDatabase(row) }) { Text("Baza") }
                            TextButton(enabled = isCurrent && !saving, onClick = { onLabel(row) }) { Text("Etykieta") }
                        }
                    }
                    if (row.amount == null) {
                        OutlinedTextField(amounts[key].orEmpty(), { amounts[key] = it }, enabled = !saving && isCurrent,
                            label = { Text("Ilość w posiłku (${row.unit})") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.fillMaxWidth().testTag("meal_quick_repair_amount"))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(enabled = picks.isNotEmpty() && isCurrent && !saving,
                modifier = Modifier.testTag("meal_quick_repair_save"),
                onClick = {
                    saving = true
                    error = null
                    savePicks(picks) { success, message ->
                        saving = false
                        if (success) onSaved() else error = message ?: "Nie udało się zapisać."
                    }
                }) { Text(if (saving) "Zapisywanie…" else "Zapisz (${picks.size})") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onClose) { Text("Zamknij") } }
    )
}
