package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.viewmodel.DayMealRebalance
import com.example.viewmodel.DayMealRebalanceWorkflow
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import java.text.NumberFormat
import java.util.Locale

internal data class DayMealRebalanceUiMeal(
    val id: Long,
    val slot: String,
    val title: String,
    val servings: Float,
    val totals: DayMealRebalance.Nutrition,
    val ingredients: List<DayMealRebalanceWorkflow.PortionIngredient> = emptyList(),
)

/** Read-only until the user explicitly accepts the preview. Calculation and persistence live outside this sheet. */
@Composable
internal fun DayMealRebalanceSheet(
    meals: List<DayMealRebalanceUiMeal>,
    before: DayMealRebalance.Nutrition?,
    goal: DayMealRebalance.Nutrition?,
    preview: DayMealRebalance.Preview?,
    selectedIds: Set<Long>,
    onSelectionChange: (Set<Long>) -> Unit,
    onPreview: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    loading: Boolean = false,
    saving: Boolean = false,
    message: String? = null,
) {
    val busy = loading || saving
    val ids = meals.map { it.id }.toSet()
    val selection = selectedIds.intersect(ids)
    val validPreview = preview?.takeIf { candidate ->
        candidate.changes.isNotEmpty() && candidate.changes.all { it.id in selection }
    }
    val displayedBefore = validPreview?.before ?: before
    val pickerScroll = rememberScrollState()
    val previewScroll = rememberScrollState()
    MangoEditSheet(
        title = { Text("Przelicz dzień") },
        onDismissRequest = { if (!saving) onDismiss() },
        dismissEnabled = !saving,
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 440.dp)
                    .verticalScroll(if (validPreview == null) pickerScroll else previewScroll),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    if (validPreview == null) "Wybierz posiłki, których porcje chcesz dopasować. Zjedzone i niezaznaczone posiłki pozostaną bez zmian."
                    else "Sprawdź propozycję. Porcje zmienią się dopiero po zapisie.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (displayedBefore != null) {
                    DayMealBalanceCard(displayedBefore, validPreview?.after, goal)
                }
                if (busy) {
                    LinearProgressIndicator(Modifier.fillMaxWidth())
                    Text(if (saving) "Zapisuję nowe porcje…" else "Przeliczam wybrane porcje…")
                }
                message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                if (validPreview != null) {
                    Text("Proponowane zmiany", style = MaterialTheme.typography.titleSmall)
                    val byId = meals.associateBy { it.id }
                    validPreview.changes.forEach { change ->
                        val meal = byId.getValue(change.id)
                        Surface(
                            shape = MaterialTheme.shapes.medium,
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth().testTag("day_rebalance_change_${change.id}"),
                        ) {
                            Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(meal.slot, style = MaterialTheme.typography.labelMedium)
                                Text(meal.title, style = MaterialTheme.typography.titleSmall)
                                Text("Porcja: ${rebalanceNumber(change.beforePortions.toDouble(), 2)} × → ${rebalanceNumber(change.afterPortions.toDouble(), 2)} ×")
                                Text("${rebalanceNumber(change.before.kcal, 0)} → ${rebalanceNumber(change.after.kcal, 0)} kcal")
                                Text(
                                    "Po zmianie: B ${rebalanceNumber(change.after.protein)} g · W ${rebalanceNumber(change.after.carbs)} g · T ${rebalanceNumber(change.after.fat)} g",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                if (meal.ingredients.isNotEmpty()) {
                                    var quantities by remember(change.id) { mutableStateOf(false) }
                                    TextButton(onClick = { quantities = !quantities }) {
                                        Text(if (quantities) "Ukryj ilości składników" else "Pokaż ilości składników")
                                    }
                                    if (quantities) meal.ingredients.forEach { item ->
                                        val scale = change.afterPortions.toDouble() / change.beforePortions
                                        Text("${item.name}: ${rebalanceNumber(item.quantity, 2)} → ${rebalanceNumber(item.quantity * scale, 2)} ${item.unit}",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                }
                            }
                        }
                    }
                    if (!saving) TextButton(
                        onClick = { onSelectionChange(selection) },
                        modifier = Modifier.testTag("day_rebalance_edit_selection"),
                    ) { Text("Zmień wybór posiłków") }
                } else if (meals.isNotEmpty()) {
                    Text("Wybrane: ${selection.size} z ${meals.size}", style = MaterialTheme.typography.titleSmall)
                    meals.forEach { meal ->
                        val checked = meal.id in selection
                        Row(
                            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .toggleable(checked, enabled = !busy, role = Role.Checkbox) { next ->
                                    onSelectionChange(if (next) selection + meal.id else selection - meal.id)
                                }
                                .testTag("day_rebalance_select_${meal.id}").padding(vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(checked = checked, onCheckedChange = null, enabled = !busy)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(meal.slot, style = MaterialTheme.typography.labelMedium)
                                Text(meal.title, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "${rebalanceNumber(meal.servings.toDouble(), 2)} × · ${rebalanceNumber(meal.totals.kcal, 0)} kcal",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                        }
                    }
                } else if (!loading && message == null) {
                    Text("Nie ma posiłków, których porcje można teraz dopasować.")
                }
            }
        },
        confirmButton = {
            if (validPreview == null) {
                TextButton(
                    onClick = onPreview,
                    enabled = selection.isNotEmpty() && !busy,
                    modifier = Modifier.testTag("day_rebalance_preview"),
                ) { Text("Pokaż propozycję") }
            } else {
                TextButton(
                    onClick = onSave,
                    enabled = !busy,
                    modifier = Modifier.testTag("day_rebalance_save"),
                ) { Text("Zapisz zmiany") }
            }
        },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !saving) { Text("Zamknij") } },
    )
}

@Composable
private fun DayMealBalanceCard(
    before: DayMealRebalance.Nutrition,
    after: DayMealRebalance.Nutrition?,
    goal: DayMealRebalance.Nutrition?,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().testTag("day_rebalance_totals"),
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (after == null) "Bilans całego dnia" else "Bilans dnia po przeliczeniu",
                style = MaterialTheme.typography.titleSmall,
            )
            fun value(a: Double?, b: Double?, unit: String, digits: Int = 1): String =
                if (after == null) "${rebalanceNumber(a, digits)} $unit"
                else "${rebalanceNumber(a, digits)} → ${rebalanceNumber(b, digits)} $unit"
            Text(value(before.kcal, after?.kcal, "kcal", 0), style = MaterialTheme.typography.titleMedium)
            goal?.let { Text("Cel dnia: ${rebalanceNumber(it.kcal, 0)} kcal", style = MaterialTheme.typography.bodySmall) }
            Text("Białko: ${value(before.protein, after?.protein, "g")}", style = MaterialTheme.typography.bodySmall)
            Text("Węglowodany: ${value(before.carbs, after?.carbs, "g")}", style = MaterialTheme.typography.bodySmall)
            Text("Tłuszcze: ${value(before.fat, after?.fat, "g")}", style = MaterialTheme.typography.bodySmall)
            if (listOf(before.protein, before.carbs, before.fat).any { it == null }) {
                Text("— brak danych", style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}

private fun rebalanceNumber(value: Double?, maxDecimals: Int = 1): String =
    value?.takeIf { it.isFinite() }?.let {
        NumberFormat.getNumberInstance(Locale.forLanguageTag("pl-PL")).apply {
            maximumFractionDigits = maxDecimals
            isGroupingUsed = false
        }.format(it)
    } ?: "—"
