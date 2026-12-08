package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.RecipeEntity
import com.example.viewmodel.MangoLunchRoulette

/** "Dodaj do jadłospisu" invokes the standard planning sheet; the dialog never saves anything. */
@Composable
fun MangoLunchRouletteDialog(
    recipes: List<RecipeEntity>,
    preparationMinutes: (RecipeEntity) -> Int?,
    onDismiss: () -> Unit,
    onOpenRecipe: (RecipeEntity) -> Unit,
    onAddToPlan: (RecipeEntity) -> Unit,
) {
    var fastOnly by rememberSaveable { mutableStateOf(false) }
    var allCategories by rememberSaveable { mutableStateOf(false) }
    var chosenId by rememberSaveable { mutableStateOf<Long?>(null) }
    var spinEvent by remember { mutableIntStateOf(0) }
    val candidates = MangoLunchRoulette.eligible(recipes, allCategories, fastOnly, preparationMinutes)
    val chosen = candidates.firstOrNull { it.id == chosenId }
    val reduced = LocalReducedMangoMotion.current
    val spin = remember { Animatable(0f) }
    LaunchedEffect(spinEvent, reduced) {
        spin.snapTo(0f)
        if (spinEvent > 0 && !reduced) {
            spin.animateTo(17f, tween(100))
            spin.animateTo(-8f, tween(100))
            spin.animateTo(0f, tween(100))
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("mango_lunch_roulette"),
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FitMangoAssetIcon(R.drawable.fit_clay_meal,
                    modifier = Modifier.size(38.dp).rotate(if (reduced) 0f else spin.value))
                Text("Mango losuje obiad")
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("Losowanie z Twoich zapisanych przepisów.")
                FilterChip(
                    selected = fastOnly,
                    onClick = { fastOnly = !fastOnly; chosenId = null },
                    label = { Text("Do 20 minut") },
                    modifier = Modifier.testTag("mango_lunch_fast"),
                )
                if (allCategories) {
                    TextButton(onClick = { allCategories = false; chosenId = null }) { Text("Tylko obiady") }
                }
                if (fastOnly) Text("Filtr uwzględnia tylko przepisy z podanym czasem.",
                    style = MaterialTheme.typography.bodySmall)
                when {
                    recipes.isEmpty() -> Text("Zapisz przepis, żeby mieć z czego losować.")
                    candidates.isEmpty() -> {
                        Text(if (fastOnly) "Nie ma tu przepisów z podanym czasem do 20 minut."
                            else "Nie masz zapisanych przepisów w kategorii Obiad.")
                        if (fastOnly) TextButton(onClick = { fastOnly = false; chosenId = null },
                            modifier = Modifier.testTag("mango_lunch_remove_time")) { Text("Losuj bez limitu czasu") }
                        if (!allCategories && recipes.none(MangoLunchRoulette::isLunch)) {
                            TextButton(onClick = { allCategories = true; chosenId = null },
                                modifier = Modifier.testTag("mango_lunch_all_categories")) { Text("Użyj wszystkich kategorii") }
                        }
                    }
                    chosen != null -> {
                        HorizontalDivider()
                        Text(chosen.title, style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.testTag("mango_lunch_result"))
                        val minutes = MangoLunchRoulette.knownMinutes(preparationMinutes(chosen))
                        Text(if (minutes == null) "Czas niepodany" else "$minutes min")
                        TextButton(onClick = { onOpenRecipe(chosen) }, modifier = Modifier.testTag("mango_lunch_open")) {
                            Text("Otwórz przepis")
                        }
                        Button(onClick = { onAddToPlan(chosen) }, modifier = Modifier.testTag("mango_lunch_add")) {
                            Text("Dodaj do jadłospisu")
                        }
                    }
                    else -> Unit
                }
            }
        },
        confirmButton = {
            Button(
                enabled = candidates.isNotEmpty() && (chosen == null || candidates.size > 1),
                onClick = {
                    MangoLunchRoulette.draw(candidates, chosenId)?.let { candidate ->
                        chosenId = candidate.id
                        spinEvent++
                    }
                },
                modifier = Modifier.testTag("mango_lunch_draw"),
            ) { Text(if (chosen == null) "Losuj" else "Losuj ponownie") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Zamknij") } },
    )
}
