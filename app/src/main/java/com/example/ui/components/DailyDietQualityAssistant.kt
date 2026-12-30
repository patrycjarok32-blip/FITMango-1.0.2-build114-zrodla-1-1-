package com.example.ui.components

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.DietQualitySupport
import com.example.viewmodel.MealFiberSupport
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

/** Inline inside the existing balance card. Nothing is logged, edited or shared. */
@Composable
internal fun DailyDietQualityAssistant(
    date: LocalDate,
    meals: List<MealPlanEntity>,
    recipes: List<RecipeEntity>,
    ingredients: List<RecipeIngredientEntity>,
    targetProtein: Int?,
    paused: Boolean,
) {
    if (paused || meals.isEmpty()) return
    // Small daily diaries are cheap to assess immediately; a large imported library
    // still runs off the UI thread. This also avoids flashing a missing card while
    // a tiny snapshot moves from a background dispatcher back to the UI.
    val small = meals.size <= 8 && recipes.size <= 24 && ingredients.size <= 128 &&
        recipes.all { it.ingredients.length <= 4000 }
    val report = if (small) {
        remember(date, meals, recipes, ingredients, targetProtein) {
            DietQualitySupport.assess(date, meals, recipes, ingredients, targetProtein)
        }
    } else key(date) {
        val state by produceState<DietQualitySupport.Report?>(null, meals, recipes, ingredients, targetProtein) {
            value = null
            value = withContext(Dispatchers.Default) {
                DietQualitySupport.assess(date, meals, recipes, ingredients, targetProtein)
            }
        }
        state
    }
    report?.let { DietQualitySummary(it, date) }
}

@Composable
internal fun DietQualitySummary(report: DietQualitySupport.Report, date: LocalDate) {
    var expanded by rememberSaveable(date.toString()) { mutableStateOf(false) }
    Column(Modifier.fillMaxWidth().testTag("diet_quality_assistant"), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        HorizontalDivider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Asystent jakości diety", style = MaterialTheme.typography.titleSmall)
                Text("Makra: ${report.completeMeals}/${report.meals.size} zapisanych posiłków",
                    style = MaterialTheme.typography.labelSmall, modifier = Modifier.testTag("diet_quality_coverage"))
            }
            TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("diet_quality_details"),
                contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(if (expanded) "Zwiń" else "Szczegóły")
            }
        }
        Text(report.advice, style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag("diet_quality_advice"))
        if (expanded) {
            fun protein(value: Int?) = value?.let { "$it g" } ?: "brak pełnych danych"
            Text("Białko zjedzone: ${protein(report.eatenProtein)} • cały zapisany dzień: ${protein(report.recordedProtein)}" +
                (report.targetProtein?.let { " • cel z profilu: $it g" } ?: ""),
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("diet_quality_protein_totals"))
            report.meals.forEachIndexed { index, meal ->
                val status = when {
                    meal.finished -> "zjedzone: ${protein(meal.eatenProtein)}"
                    meal.eatenComponents == 0 -> "zaplanowane: ${protein(meal.protein)}"
                    else -> "częściowo zjedzone: ${protein(meal.eatenProtein)} • cały posiłek: ${protein(meal.protein)}"
                }
                Text("${meal.category} • $status", style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.testTag("diet_quality_meal_$index"))
            }
            fun fibre(summary: MealFiberSupport.Summary): String {
                if (summary.components == 0) return "brak zjedzonych wpisów"
                if (!summary.hasData) return "brak odczytu"
                fun amount(value: Double) = String.format(Locale.forLanguageTag("pl"), "%.1f g", value)
                return listOfNotNull(summary.labelGrams?.let { "z Open Food Facts: ${amount(it)}" },
                    summary.referenceGrams?.let { "szacunek z tabel NHS: ${amount(it)}" }).joinToString(" • ") +
                    " (${summary.knownItems}/${summary.items} zapisanych składników lub produktów)"
            }
            Text("Błonnik zjedzony: ${fibre(report.fiberEaten)}\n" +
                "Błonnik w całym zapisanym dniu: ${fibre(report.fiberRecorded)}\n" +
                "${report.fiberKnownMeals}/${report.meals.size} posiłków z co najmniej częściowymi danymi. " +
                "To wartości z rozpoznanych źródeł, nie pełna suma dnia. Brak danych nie oznacza 0 g.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("diet_quality_fiber"))
            if (report.fiberRecorded.referenceGrams != null) Text(
                "Źródła typowych wartości: University Hospitals Plymouth NHS Trust i Worcestershire Acute Hospitals NHS Trust.",
                style = MaterialTheme.typography.labelSmall)
            if (report.produceEntries > 0) Text(
                "Rozpoznane zjedzone warzywa i owoce: " +
                    (report.produceGrams?.let { "$it g z odczytanych ilości" } ?: "brak gramatur") +
                    " (${report.produceKnownEntries}/${report.produceEntries} rozpoznanych składników). To nie pomiar błonnika.",
                style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("diet_quality_produce"))
            Text("${report.finishedMeals}/${report.meals.size} zapisanych posiłków zjedzono w całości. " +
                "Plan to nie spożycie. Pokrycie dotyczy zapisanych posiłków, nie kompletności całego dnia. " +
                "Wartości odżywcze mogą być szacunkowe; sugestia nie zmienia kalorii ani planu.",
                style = MaterialTheme.typography.labelSmall)
        }
    }
}
