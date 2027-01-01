package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.RecipeDuplicateSupport
import com.example.viewmodel.RecipeMergeResult

/** A reviewed group at a time so similarly named, genuinely different dishes stay visible. */
@Composable
internal fun RecipeDuplicateReviewDialog(
    recipes: List<RecipeEntity>, ingredients: List<RecipeIngredientEntity>,
    onDismiss: () -> Unit,
    onMerge: (Long, List<Long>, (RecipeMergeResult?, String?) -> Unit) -> Unit,
    onBulkMerge: ((Map<Long, List<Long>>, (RecipeMergeResult?, String?) -> Unit) -> Unit)? = null
) {
    val groups = remember(recipes) { RecipeDuplicateSupport.groups(recipes) }
    val rows = remember(ingredients) { ingredients.groupBy { it.recipeId } }
    var index by remember { mutableIntStateOf(0) }
    val group = groups.getOrNull(index.coerceIn(0, (groups.size - 1).coerceAtLeast(0)))
    var keeperId by remember(group?.map { it.id }) { mutableLongStateOf(group?.firstOrNull()?.id ?: 0L) }
    val keeper = group?.firstOrNull { it.id == keeperId }
    val mergeable = remember(group, keeper, rows) {
        if (keeper == null) emptyList() else group.orEmpty().filter { it.id != keeper.id &&
            RecipeDuplicateSupport.ratio(it, keeper, rows[it.id].orEmpty(), rows[keeper.id].orEmpty()) != null
        }
    }
    var selected by remember(keeperId, mergeable.map { it.id }) { mutableStateOf(mergeable.map { it.id }.toSet()) }
    val bulk = remember(groups, rows) { groups.mapNotNull { entries ->
        val preferred = entries.first()
        val matches = entries.drop(1).filter { candidate ->
            RecipeDuplicateSupport.ratio(candidate, preferred, rows[candidate.id].orEmpty(), rows[preferred.id].orEmpty()) != null
        }.map { it.id }
        if (matches.isEmpty()) null else preferred.id to matches
    }.toMap() }
    val bulkCount = bulk.values.sumOf { it.size }
    var confirmBulk by remember(bulk) { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }
    val onFinished: (RecipeMergeResult?, String?) -> Unit = { merged, error ->
        working = false
        confirmBulk = false
        result = error ?: merged?.let { "Połączono: ${it.removed}. Zachowano bez zmian: ${it.retained} (historia, zestaw lub niezgodne dane)." }
    }
    AlertDialog(
        onDismissRequest = { if (!working) onDismiss() },
        title = { Text("Przegląd duplikatów") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()).testTag("recipe_duplicate_review"),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Grupy o tej samej nazwie: ${groups.size}. Wybierz kartę, którą chcesz zachować. Różne porcje łączymy tylko wtedy, gdy da się zachować ilość, kalorie i makro posiłków.")
                if (onBulkMerge != null && bulkCount > 0) {
                    if (confirmBulk) {
                        Text("Do sprawdzenia: $bulkCount kopii z ${bulk.size} grup. Zachowamy preferowaną kartę 100 g/ml, ulubioną lub ze zdjęciem. Niepewne dane pozostaną osobno.")
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(enabled = !working, onClick = { confirmBulk = false }) { Text("Anuluj") }
                            TextButton(enabled = !working, onClick = {
                                working = true
                                onBulkMerge(bulk, onFinished)
                            }, modifier = Modifier.testTag("recipe_duplicate_bulk_confirm")) { Text("Potwierdź") }
                        }
                    } else OutlinedButton(enabled = !working, onClick = { confirmBulk = true },
                        modifier = Modifier.fillMaxWidth().testTag("recipe_duplicate_bulk")) { Text("Połącz wszystkie bezpieczne ($bulkCount)") }
                }
                if (group == null) Text("Brak powtarzających się nazw.") else {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(enabled = !working && index > 0, onClick = { index-- }) { Text("←") }
                        Text("${(index.coerceAtMost(groups.lastIndex)) + 1}/${groups.size}")
                        TextButton(enabled = !working && index < groups.lastIndex, onClick = { index++ }) { Text("→") }
                    }
                    Text(group.first().title, style = MaterialTheme.typography.titleMedium)
                    group.forEach { candidate ->
                        val basis = RecipeDuplicateSupport.productBasis(candidate, rows[candidate.id].orEmpty())
                        val compatible = mergeable.any { it.id == candidate.id }
                        Column(Modifier.fillMaxWidth().clickable(enabled = !working) { keeperId = candidate.id }
                            .testTag("recipe_duplicate_row_${candidate.id}")) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                RadioButton(selected = keeperId == candidate.id, enabled = !working,
                                    onClick = { keeperId = candidate.id }, modifier = Modifier.testTag("recipe_duplicate_keeper_${candidate.id}"))
                                RecipePhoto(candidate.imageUrl, candidate.title, Modifier.size(48.dp), showIllustrationLabel = false)
                                Spacer(Modifier.width(6.dp))
                                Column(Modifier.weight(1f)) {
                                    Text("${candidate.calories} kcal · B ${candidate.protein} g · W ${candidate.carbs} g · T ${candidate.fat} g")
                                    Text(basis?.let { "${it.amount} ${it.unit} na porcję" } ?: "Zapisana porcja")
                                    if (basis?.amount == 100f) Text("Baza 100 g/ml", style = MaterialTheme.typography.labelSmall)
                                    Text(if (candidate.isFavorite) "Ulubione" else candidate.source.take(54),
                                        style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            if (keeperId != candidate.id) {
                                if (compatible) Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = candidate.id in selected, enabled = !working,
                                        onCheckedChange = { include -> selected = if (include) selected + candidate.id else selected - candidate.id },
                                        modifier = Modifier.testTag("recipe_duplicate_include_${candidate.id}"))
                                    Text("Połącz z wybraną kartą")
                                } else Text("Różne dane lub brak pewności — pozostaje osobno.", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        HorizontalDivider()
                    }
                    Text("Zdjęcie wybranej karty pozostanie, a ulubione zostaną zachowane. Posiłki i historia, których nie można bezpiecznie przeliczyć, nie zostaną usunięte. Zapisane zestawy i aktywne cofanie zmian są chronione.",
                        style = MaterialTheme.typography.bodySmall)
                }
                result?.let { Text(it, modifier = Modifier.testTag("recipe_duplicate_result")) }
            }
        },
        confirmButton = {
            TextButton(enabled = !working && keeper != null && selected.isNotEmpty(),
                onClick = {
                    working = true
                    onMerge(keeperId, selected.toList(), onFinished)
                }, modifier = Modifier.testTag("recipe_duplicate_merge")) { Text("Połącz wybrane (${selected.size})") }
        },
        dismissButton = { TextButton(enabled = !working, onClick = onDismiss) { Text("Zamknij") } }
    )
}
