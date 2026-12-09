package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.MealRepairBatch
import kotlinx.coroutines.CancellationException

@Composable
internal fun MealRepairBatchSheet(viewModel: DietaViewModel, onClose: () -> Unit) {
    var batch by remember { mutableStateOf<MealRepairBatch?>(null) }
    var retry by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var result by remember { mutableStateOf<String?>(null) }
    val excluded = remember { mutableStateMapOf<Long, Boolean>() }
    LaunchedEffect(retry) {
        batch = null
        result = null
        error = null
        excluded.clear()
        scanning = true
        try {
            batch = viewModel.previewMealRepairBatch()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "Nie udało się sprawdzić jadłospisu. Spróbuj ponownie."
        } finally {
            scanning = false
        }
    }
    val entries = batch?.entries.orEmpty()
    val selected = entries.filter { excluded[it.meal.id] != true }
    MangoEditSheet(
        title = { Text("Uzupełnij cały jadłospis") },
        dismissEnabled = !saving,
        onDismissRequest = { if (!saving) onClose() },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Uzupełnimy tylko brakujące wartości, gdy znamy ilość. Przepisy i zapisane dane zostaną bez zmian.")
                if (scanning) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text("Sprawdzam jadłospis…")
                }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                result?.let { Text(it, modifier = Modifier.testTag("meal_repair_batch_result")) }
                if (!scanning && result == null) batch?.let { preview ->
                    val review = preview.reviewCount
                    if (entries.isEmpty()) Text("Nie ma braków, które da się bezpiecznie uzupełnić automatycznie.")
                    else {
                        Text("Zaznaczone posiłki: ${selected.size} z ${entries.size}")
                        Text("Może to zaktualizować bilans także w minionych dniach.", style = MaterialTheme.typography.bodySmall)
                        LazyColumn(Modifier.heightIn(max = 285.dp)) {
                            items(entries, key = { it.meal.id }) { entry ->
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val checked = excluded[entry.meal.id] != true
                                    Checkbox(checked, enabled = !saving,
                                        onCheckedChange = { excluded[entry.meal.id] = !it })
                                    Column {
                                        Text(entry.meal.recipeTitle)
                                        val names = entry.picks.joinToString(", ") { it.row.ingredient.ingredientName }
                                        Text("${entry.meal.dayOfWeek} · $names", style = MaterialTheme.typography.bodySmall)
                                        if (entry.picks.any { it.row.suggestionIsReference }) Text("Zawiera wartości orientacyjne z USDA",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    if (review > 0) Text("Do uzupełnienia ręcznego: $review pozycji (brak ilości lub pewnego dopasowania).",
                        style = MaterialTheme.typography.bodySmall)
                }
                if (!scanning && !saving && (batch == null || result != null)) {
                    TextButton(onClick = { retry++ }) { Text("Sprawdź ponownie") }
                }
            }
        },
        confirmButton = {
            if (result == null && selected.isNotEmpty()) TextButton(
                enabled = !scanning && !saving,
                modifier = Modifier.testTag("meal_repair_batch_save"),
                onClick = {
                    saving = true
                    error = null
                    viewModel.saveMealRepairBatch(selected) { saved, message ->
                        saving = false
                        if (saved == null) error = message
                        else {
                            val skipped = selected.size - saved
                            result = "Uzupełnione posiłki: $saved." +
                                if (skipped > 0) " Pominięte po zmianie danych: $skipped." else ""
                        }
                    }
                }
            ) { Text(if (saving) "Zapisywanie…" else "Zapisz (${selected.size})") }
        },
        dismissButton = { TextButton(enabled = !saving, onClick = onClose) { Text("Zamknij") } }
    )
}
