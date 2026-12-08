package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.ShoppingItemEntity
import com.example.ui.theme.MutedSurface1
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.SportPlan
import com.example.viewmodel.TrainingWeekMeals
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
internal fun TrainingWeekMealsCard(
    selectedDate: LocalDate,
    today: LocalDate,
    plans: List<SportPlan>,
    recipes: List<RecipeEntity>,
    meals: List<MealPlanEntity>,
    shopping: List<ShoppingItemEntity>,
    finishedByDate: Map<String, Int>,
    targetCalories: Int?,
    closedDates: Set<String>,
    onSave: (TrainingWeekMeals.Week, (String) -> Unit) -> Unit,
) {
    val monday = TrainingWeekMeals.monday(selectedDate)
    val labels = remember(monday) { MealPlannerSupport.weekDays(monday) }
    var cached by remember(monday) { mutableStateOf<TrainingWeekMeals.Week?>(null) }
    val generation = remember(monday, today, plans, recipes, meals, targetCalories, closedDates) { Any() }
    var readyGeneration by remember { mutableStateOf<Any?>(null) }
    LaunchedEffect(generation) {
        val previous = cached
        cached = withContext(Dispatchers.Default) {
            TrainingWeekMeals.project(monday, today, plans, meals, recipes, targetCalories, closedDates, previous)
        }
        readyGeneration = generation
    }
    val week = cached
    val ready = week != null && readyGeneration === generation
    var expanded by rememberSaveable { mutableStateOf(false) }
    var openDay by rememberSaveable(monday.toString()) { mutableStateOf<String?>(null) }
    var pending by remember { mutableStateOf<TrainingWeekMeals.Week?>(null) }
    var saving by remember { mutableStateOf(false) }
    var feedback by remember { mutableStateOf<String?>(null) }
    var feedbackDate by remember { mutableStateOf<String?>(null) }

    fun saveSnapshot(snapshot: TrainingWeekMeals.Week, date: String? = null) {
        if (saving) return
        saving = true
        feedback = null
        feedbackDate = date
        onSave(snapshot) { result ->
            saving = false
            feedback = result
        }
    }
    val total = week?.days?.sumOf { it.suggestions.size }
    val shoppingForWeek = remember(shopping, monday) { shopping.filter { it.weekStart == monday.toString() } }

    Surface(color = MutedSurface1, shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth().testTag("training_week_meals")) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Jadłospis pod trening", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text("${labels.first().dateLabel}–${labels.last().dateLabel} • " + when {
                !ready -> "Sprawdzam jadłospis i treningi…"
                total == 0 -> "Brak nowych propozycji"
                else -> "Propozycje: $total"
            }, style = MaterialTheme.typography.bodyMedium)
            OutlinedButton(onClick = {
                if (!expanded) openDay = selectedDate.toString()
                expanded = !expanded
            }, modifier = Modifier.testTag("training_week_toggle")) {
                Text(if (expanded) "Zwiń tydzień" else "Pokaż tydzień")
            }
            if (expanded) {
                Text("Wybierz „Dodaj” przy daniu, żeby zapisać jedną porcję na wybrany dzień. Zapisane posiłki się nie zmienią.",
                    style = MaterialTheme.typography.bodySmall)
                week?.days?.forEachIndexed { index, day ->
                    val date = day.date.toString()
                    TextButton(onClick = { openDay = if (openDay == date) null else date },
                        modifier = Modifier.fillMaxWidth().testTag("training_week_day_$date")) {
                        Text("${labels[index].displayWithDate} • ${day.saved.size} zapis. • ${day.suggestions.size} prop.")
                    }
                    if (openDay == date) {
                        val titles = day.plans.filterNot { it.rest }.joinToString(", ") { it.title }
                        val sessionLabel = titles.ifBlank {
                            if (day.plans.any { it.rest }) "Odpoczynek" else "Bez zaplanowanego treningu"
                        }
                        val finished = finishedByDate[date] ?: 0
                        Text(sessionLabel + if (finished > 0) " • ukończone: $finished" else "",
                            fontWeight = FontWeight.SemiBold)
                        when {
                            day.closed -> Text("Dzień minął lub jest zatwierdzony. Nie dodaję propozycji.",
                                style = MaterialTheme.typography.bodySmall)
                            day.suggestions.isEmpty() -> Text("Nie ma pustych pór z pasującymi przepisami.",
                                style = MaterialTheme.typography.bodySmall)
                            else -> {
                                if (day.focus != TrainingWeekMeals.Focus.REGULAR) {
                                    Text(day.focus.label, style = MaterialTheme.typography.bodySmall)
                                }
                                day.suggestions.forEach { suggestion ->
                                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text("${suggestion.slot}: ${suggestion.recipe.title}",
                                            modifier = Modifier.weight(1f)
                                                .testTag("training_week_suggestion_${suggestion.recipe.id}"),
                                            style = MaterialTheme.typography.bodyMedium)
                                        TextButton(
                                            enabled = !saving && ready,
                                            onClick = {
                                                week?.let { snapshot ->
                                                    saveSnapshot(snapshot.copy(days = listOf(
                                                        day.copy(suggestions = listOf(suggestion))
                                                    )), date)
                                                }
                                            },
                                            modifier = Modifier
                                                .testTag("training_week_add_${date}_${suggestion.slot}_${suggestion.recipe.id}")
                                                .semantics {
                                                    contentDescription = "Dodaj ${suggestion.recipe.title} do jadłospisu: " +
                                                        "${suggestion.slot}, ${labels[index].displayWithDate}, jedna porcja"
                                                },
                                        ) { Text("Dodaj") }
                                    }
                                }
                            }
                        }
                        if (feedbackDate == date) feedback?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("Zakupy: ${shoppingForWeek.count { !it.isChecked }} do kupienia / ${shoppingForWeek.size} pozycji",
                    style = MaterialTheme.typography.bodySmall)
                if (week != null && total != null && total > 0) {
                    Button(enabled = !saving && ready, onClick = { pending = week },
                        modifier = Modifier.testTag("training_week_review")) {
                        Text(if (saving) "Zapisuję…" else "Dodaj propozycje tygodnia")
                    }
                }
            }
            if (!expanded || feedbackDate == null || feedbackDate != openDay || week == null) {
                feedback?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
            }
        }
    }
    pending?.let { snapshot ->
        val upToDate = ready && snapshot === week
        AlertDialog(onDismissRequest = { pending = null },
            title = { Text(if (upToDate) "Dodać propozycje do jadłospisu?" else "Propozycje się zmieniły") },
            text = {
                Text(if (upToDate) "Dodam ${snapshot.days.sumOf { it.suggestions.size }} posiłków po jednej porcji, tylko w pustych porach. Niczego nie zamienię."
                    else "Wróć do podglądu i sprawdź aktualne propozycje.")
            },
            confirmButton = {
                if (upToDate) TextButton(onClick = {
                    pending = null
                    saveSnapshot(snapshot)
                }, modifier = Modifier.testTag("training_week_save")) { Text("Dodaj posiłki") }
            },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("Wróć") } })
    }
}
