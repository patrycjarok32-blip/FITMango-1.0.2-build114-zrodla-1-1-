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
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun MealQuickRepairSheet(
    meal: MealPlanEntity, recipe: RecipeEntity?, detail: MealDetailPresentation, catalog: List<RecipeIngredientEntity>,
    viewModel: DietaViewModel, isCurrent: Boolean,
    onDatabase: (ResolvedMealIngredientItem) -> Unit, onLabel: (ResolvedMealIngredientItem) -> Unit, onClose: () -> Unit,
    visible: Boolean = true, onSaved: () -> Unit = {},
) {
    var rows by remember(detail, catalog) { mutableStateOf<List<MealRepairRow>?>(null) }
    val amounts = remember { mutableStateMapOf<String, String>() }
    val skipped = remember { mutableStateMapOf<String, Boolean>() }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(detail, catalog, visible) {
        if (visible) rows = withContext(Dispatchers.Default) { MealRepairSupport.build(detail, catalog) }
    }
    if (!visible) return
    val picks = rows.orEmpty().mapNotNull { row ->
        val key = row.ingredient.originalIngredientName
        row.proposed(amounts[key].orEmpty(), skipped[key] != true)
    }
    MangoEditSheet(
        onDismissRequest = { if (!saving) onClose() }, dismissEnabled = !saving,
        title = { Text("Uzupełnij ten posiłek") },
        text = {
            Column(Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Zapis zmieni tylko ten posiłek. Zapisane wartości mają pierwszeństwo.")
                if (picks.isNotEmpty()) Text("Gotowe do zapisu: ${picks.size}", style = MaterialTheme.typography.titleSmall)
                if (!isCurrent && !saving) Text("Odświeżam składniki…")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                if (rows == null) Text("Dopasowuję składniki…")
                if (rows?.isEmpty() == true && isCurrent) Text(if (detail.missing.isEmpty()) "Wszystkie braki uzupełnione."
                    else "Pozostałe składniki uzupełnij w szczegółach posiłku.")
                if (rows?.isNotEmpty() == true && isCurrent) Text("Pozostało: ${rows?.size}", style = MaterialTheme.typography.bodySmall)
                rows.orEmpty().forEach { row ->
                    val key = row.ingredient.originalIngredientName
                    Text(row.ingredient.ingredientName, style = MaterialTheme.typography.titleSmall)
                    row.suggestion?.let { candidate ->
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
                    if (row.missingNutrition && row.suggestion == null) {
                        Text("Brak pewnego dopasowania", style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(enabled = isCurrent && !saving, onClick = { onDatabase(row.ingredient) }) { Text("Baza") }
                            TextButton(enabled = isCurrent && !saving, onClick = { onLabel(row.ingredient) }) { Text("Etykieta") }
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
                    viewModel.saveQuickMealRepair(meal, recipe, detail.scopedRows, picks) { success, message ->
                        saving = false
                        if (success) onSaved() else error = message ?: "Nie udało się zapisać."
                    }
                }) { Text(if (saving) "Zapisywanie…" else "Zapisz (${picks.size})") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onClose) { Text("Zamknij") } }
    )
}
