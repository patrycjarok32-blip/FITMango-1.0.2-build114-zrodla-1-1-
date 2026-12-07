package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.MealPlanEntity
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.MealQueueSupport

private fun dashboardMealCategory(meal: MealPlanEntity): String? =
    meal.mealType.takeIf { it.isNotBlank() }?.let(MealPlannerSupport::normalizeMealType)

internal fun nextDashboardMeal(meals: List<MealPlanEntity>, date: String): MealPlanEntity? {
    val slots = MealPlannerSupport.MEAL_CATEGORIES.map { it.canonicalName }
    val today = meals.filter { MealPlannerSupport.matchesDay(it.dayOfWeek, date) }
    return MealQueueSupport.remaining(today, date).minWithOrNull(
        compareBy<MealPlanEntity> { meal ->
            val category = dashboardMealCategory(meal)
            slots.indexOfFirst { it == category }.takeIf { it >= 0 } ?: slots.size
        }.thenBy { it.id }
    )
}

internal fun dashboardMealArtwork(meal: MealPlanEntity): Int = when (dashboardMealCategory(meal)) {
    "Śniadanie", "II śniadanie" -> R.drawable.fit_clay_breakfast
    "Przekąska" -> R.drawable.fit_clay_snack
    "Kolacja" -> R.drawable.fit_clay_dinner
    else -> R.drawable.fit_clay_meal
}

@Composable
internal fun DashboardNextMealCard(meal: MealPlanEntity?, onOpenMealPlan: () -> Unit) {
    Card(Modifier.fillMaxWidth().testTag("home3_next_meal")) {
        Row(
            modifier = Modifier.padding(14.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("Kolejny posiłek", style = MaterialTheme.typography.titleMedium)
                if (meal != null) {
                    dashboardMealCategory(meal)?.let {
                        Text(it, style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(meal.recipeTitle.ifBlank { "Zaplanowany posiłek" },
                        style = MaterialTheme.typography.bodyMedium, maxLines = 2,
                        overflow = TextOverflow.Ellipsis)
                } else {
                    Text("Nie ma więcej zaplanowanych posiłków na dziś.",
                        style = MaterialTheme.typography.bodySmall)
                }
                TextButton(onClick = onOpenMealPlan, modifier = Modifier.testTag("home3_open_next_meal")) {
                    Text("Otwórz jadłospis")
                }
            }
            if (meal != null) {
                // Decorative only: artwork represents the meal category, not the contents of the recipe.
                FitMangoAssetIcon(dashboardMealArtwork(meal), modifier = Modifier.size(80.dp)
                    .testTag("home3_next_meal_art"))
            }
        }
    }
}
