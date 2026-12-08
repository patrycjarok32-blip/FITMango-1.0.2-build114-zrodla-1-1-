package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.RecentMealRepeat
import com.example.viewmodel.RecentMealRepeatSupport
import java.time.LocalDate
import java.time.format.DateTimeFormatter

@Composable
internal fun RecentMealRepeatCard(
    viewModel: DietaViewModel,
    meals: List<MealPlanEntity>,
    recipes: List<RecipeEntity>,
    today: LocalDate,
    onOpenPlan: () -> Unit,
    showPicker: Boolean = false,
    onDismissPicker: () -> Unit = {},
) {
    val recipeIds = remember(recipes) { recipes.map { it.id }.toSet() }
    val suggestions = remember(meals, recipeIds, today) { RecentMealRepeatSupport.suggestions(meals, recipeIds, today) }
    var chosen by remember { mutableStateOf<RecentMealRepeat?>(null) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var savedEvent by remember { mutableIntStateOf(0) }
    var seeAll by rememberSaveable { mutableStateOf(false) }
    val dateFormat = remember { DateTimeFormatter.ofPattern("dd.MM") }

    SuccessFeedback(savedEvent, "Posiłek zapisany w dzisiejszym jadłospisie", "repeat_meal_saved")
    if (suggestions.isNotEmpty()) Card(Modifier.fillMaxWidth().testTag("dashboard_repeat_meals")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Powtórz posiłek", style = MaterialTheme.typography.titleMedium)
            (if (seeAll) suggestions else suggestions.take(2)).forEach { recent ->
                TextButton(modifier = Modifier.fillMaxWidth().testTag("repeat_meal_${recent.meal.id}"), onClick = {
                    error = null
                    chosen = recent
                }) {
                    val dateLabel = if (recent.date == today.minusDays(1)) "wczoraj" else recent.date.format(dateFormat)
                    Text("${recent.slot}: ${recent.meal.recipeTitle} • $dateLabel")
                }
            }
            if (suggestions.size > 2) TextButton(onClick = { seeAll = !seeAll }) {
                Text(if (seeAll) "Pokaż mniej" else "Pokaż więcej posiłków")
            }
        }
    }
    if (showPicker) AlertDialog(
        onDismissRequest = onDismissPicker,
        title = { Text("Powtórz posiłek") },
        text = {
            if (suggestions.isEmpty()) {
                Text("Nie ma jeszcze posiłku do powtórzenia. Tu pojawią się ostatnie posiłki pasujące do wolnych miejsc w dzisiejszym jadłospisie.")
            } else {
                Column(
                    Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    suggestions.forEach { recent ->
                        TextButton(
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("repeat_meal_pick_" + recent.meal.id),
                            onClick = {
                                error = null
                                chosen = recent
                                onDismissPicker()
                            },
                        ) {
                            val date = if (recent.date == today.minusDays(1)) "wczoraj" else recent.date.format(dateFormat)
                            Text("${recent.slot}: ${recent.meal.recipeTitle} • $date")
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (suggestions.isEmpty()) TextButton(onClick = {
                onDismissPicker()
                onOpenPlan()
            }) { Text("Otwórz jadłospis") }
        },
        dismissButton = { TextButton(onClick = onDismissPicker) { Text("Zamknij") } },
    )
    chosen?.let { recent ->
        key(recent.meal.id) {
            var amount by rememberSaveable {
                mutableStateOf(recent.meal.servings.toBigDecimal().stripTrailingZeros().toPlainString().replace('.', ','))
            }
            val servings = RecentMealRepeatSupport.parseServings(amount)
            MangoEditSheet(
                onDismissRequest = { chosen = null },
                dismissEnabled = !saving,
                title = { Text("Powtórz posiłek", style = MaterialTheme.typography.titleLarge) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(recent.meal.recipeTitle, style = MaterialTheme.typography.titleMedium)
                        Text("Dzisiaj · ${recent.slot}")
                        Text("Składniki zostaną przeliczone na wybraną liczbę porcji.")
                        OutlinedTextField(
                            value = amount, onValueChange = { amount = it.take(12); error = null },
                            enabled = !saving, label = { Text("Liczba porcji") }, singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            isError = amount.isNotBlank() && servings == null,
                            modifier = Modifier.fillMaxWidth().testTag("repeat_meal_servings")
                        )
                        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    }
                },
                dismissButton = { TextButton(onClick = { chosen = null }, enabled = !saving) { Text("Anuluj") } },
                confirmButton = {
                    Button(modifier = Modifier.testTag("repeat_meal_confirm"), enabled = !saving && servings != null,
                        onClick = {
                            val quantity = servings ?: return@Button
                            saving = true
                            viewModel.repeatRecentMeal(recent, today, quantity) { failure ->
                                saving = false
                                error = failure
                                if (failure == null) { chosen = null; savedEvent++ }
                            }
                        }) { Text(if (saving) "Zapisuję…" else "Dodaj na dziś") }
                }
            )
        }
    }
    if (savedEvent > 0) TextButton(onClick = onOpenPlan) { Text("Otwórz dzisiejszy jadłospis") }
}
