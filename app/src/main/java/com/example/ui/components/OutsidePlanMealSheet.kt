package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.viewmodel.MealCategorySpec

@Composable
internal fun OutsidePlanMealSheet(
    categories: List<MealCategorySpec>,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, Int?, Int?, Int?, (String?) -> Unit) -> Unit,
) {
    var slot by rememberSaveable { mutableStateOf(categories.lastOrNull()?.canonicalName.orEmpty()) }
    var expanded by remember { mutableStateOf(false) }
    var title by rememberSaveable { mutableStateOf("") }
    var calories by rememberSaveable { mutableStateOf("") }
    var protein by rememberSaveable { mutableStateOf("") }
    var carbs by rememberSaveable { mutableStateOf("") }
    var fat by rememberSaveable { mutableStateOf("") }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val kcal = calories.trim().toIntOrNull()?.takeIf { it in 1..10000 }
    fun macro(text: String) = text.trim().toIntOrNull()?.takeIf { it in 0..1000 }
    val valid = slot.isNotBlank() && title.isNotBlank() && kcal != null &&
        listOf(protein, carbs, fat).all { it.isBlank() || macro(it) != null }
    MangoEditSheet(
        title = { Text("Zjedzony posiłek spoza planu") },
        onDismissRequest = { if (!saving) onDismiss() },
        dismissEnabled = !saving,
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Doliczymy posiłek do bilansu. Nie zastąpi żadnego zaplanowanego dania.")
                Box {
                    OutlinedButton(enabled = !saving, onClick = { expanded = true }) { Text("Pora: $slot") }
                    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        categories.forEach { category ->
                            DropdownMenuItem(text = { Text(category.canonicalName) }, onClick = {
                                slot = category.canonicalName
                                expanded = false
                            })
                        }
                    }
                }
                OutlinedTextField(title, { title = it.take(120); error = null }, enabled = !saving,
                    modifier = Modifier.fillMaxWidth().testTag("outside_meal_title"), label = { Text("Nazwa") }, singleLine = true)
                @Composable fun number(value: String, update: (String) -> Unit, label: String, tag: String) {
                    OutlinedTextField(value, { update(it.take(5)); error = null }, enabled = !saving,
                        modifier = Modifier.fillMaxWidth().testTag(tag), label = { Text(label) }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                }
                number(calories, { calories = it }, "Kalorie całego posiłku (kcal)", "outside_meal_calories")
                Text("Makro jest opcjonalne. Wpisz 0 tylko wtedy, gdy masz pewność.", style = MaterialTheme.typography.bodySmall)
                number(protein, { protein = it }, "Białko (g)", "outside_meal_protein")
                number(carbs, { carbs = it }, "Węglowodany (g)", "outside_meal_carbs")
                number(fat, { fat = it }, "Tłuszcz (g)", "outside_meal_fat")
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            TextButton(enabled = valid && !saving, modifier = Modifier.testTag("outside_meal_save"), onClick = {
                if (kcal != null) {
                    saving = true
                    error = null
                    onSave(slot, title, kcal, macro(protein), macro(carbs), macro(fat)) {
                        saving = false
                        error = it
                    }
                }
            }) { Text(if (saving) "Zapisuję…" else "Zapisz jako zjedzony") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onDismiss) { Text("Anuluj") } },
    )
}
