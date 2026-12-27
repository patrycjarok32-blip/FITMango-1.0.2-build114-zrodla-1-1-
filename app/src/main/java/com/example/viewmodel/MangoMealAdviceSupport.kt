package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.UserProfileEntity
import java.time.LocalDate

/** Preferences are inferred only from favourites and actually eaten, dated meals.
 * They are a small tie-breaker; nutrition fit, meal categories and rotation remain primary. */
internal object MangoMealAdviceSupport {
    fun preferenceBonus(today: LocalDate, recipes: List<RecipeEntity>, meals: List<MealPlanEntity>): Map<Long, Int> {
        val uses = meals.asSequence().filter { it.isCompleted && it.recipeId > 0 }
            .mapNotNull { meal -> meal.completedDate?.let { MealPlannerSupport.parsePlanDate(it) }
                ?.takeIf { it in today.minusDays(60)..today.minusDays(1) }
                ?.let { meal.recipeId to it } }
            .distinct().groupingBy { it.first }.eachCount()
        return recipes.associate { recipe -> recipe.id to
            ((if (recipe.isFavorite) 6 else 0) + 2 * (uses[recipe.id] ?: 0).coerceAtMost(4)) }
    }

    data class Preview(val meals: List<MealPlanEntity>, val message: String? = null)

    /** A read-only preview, using the same dish/category rules as the main planner. */
    fun preview(today: LocalDate, hour: Int, recipes: List<RecipeEntity>, existing: List<MealPlanEntity>,
                ingredients: List<RecipeIngredientEntity>, profile: UserProfileEntity?,
                paused: Boolean, checkActive: () -> Unit = {}): Preview {
        if (paused) return Preview(emptyList(), "Przerwa od diety — bez dopasowywania do celów.")
        val goalProfile = profile ?: return Preview(emptyList(), "Brak zapisanego celu kalorii.")
        val goal = goalProfile.targetCalories.takeIf { it > 0 }
            ?: return Preview(emptyList(), "Brak zapisanego celu kalorii.")
        val date = today.toString()
        val current = existing.filter { MealPlannerSupport.matchesDay(it.dayOfWeek, date) }
        val byId = recipes.associateBy { it.id }
        val rows = ingredients.groupBy { it.recipeId }
        fun nutrition(meal: MealPlanEntity): ScaledMealNutrition {
            checkActive()
            val recipe = byId[meal.recipeId] ?: recipes.firstOrNull { it.title.equals(meal.recipeTitle, true) }
            return IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe,
                recipe?.let { rows[it.id] }.orEmpty() + rows[-meal.id].orEmpty())
        }
        fun known(n: ScaledMealNutrition) = !n.isPartial &&
            listOf(n.calories, n.protein, n.carbs, n.fat).all { it != null && it >= 0 }
        val recorded = current.associateWith(::nutrition)
        if (recorded.values.any { !known(it) })
            return Preview(emptyList(), "Uzupełnij dane posiłków przed dopasowaniem planu.")
        val total = recorded.values.sumOf { it.calories!!.toLong() }
        if (total >= goal - 30L) return Preview(emptyList(), "Zapisany plan jest już blisko celu kalorii.")
        val cutoff = mapOf("Śniadanie" to 11, "II śniadanie" to 14, "Obiad" to 17, "Przekąska" to 20, "Kolacja" to 24)
        val slots = LocalFourMealPlanner.planningSlots(recipes)
            .filter { hour < cutoff.getValue(it) }.toSet()
        if (slots.isEmpty() || recipes.isEmpty()) return Preview(emptyList(), "Brak pasujących potraw na resztę dnia.")
        val normalizedCurrent = current.map { it.copy(dayOfWeek = date, calories = recorded.getValue(it).calories!!) }
        val fixed = existing.filterNot { it in current } + normalizedCurrent
        val currentNutrition = normalizedCurrent.zip(current).associate { (normalized, original) ->
            normalized to recorded.getValue(original)
        }
        val bonus = preferenceBonus(today, recipes, existing)
        val draft = LocalFourMealPlanner.generateQuick(today, 1, recipes, fixed, goal,
            ingredientsByRecipe = rows, checkActive = checkActive, onlySlots = slots, preferenceBonusByRecipe = bonus)
        val macroGoals = LocalFourMealPlanner.Macros(goalProfile.targetProtein.toDouble(),
            goalProfile.targetCarbs.toDouble(), goalProfile.targetFat.toDouble())
        val refined = LocalFourMealPlanner.refineMacros(draft, recipes, fixed, goal, macroGoals,
            existingMacros = { meal -> currentNutrition[meal]?.let {
                LocalFourMealPlanner.Macros(it.protein!!.toDouble(), it.carbs!!.toDouble(), it.fat!!.toDouble())
            } }, history = emptyMap(), allowRepeats = true, structured = rows, checkActive = checkActive)
        var budget = goal.toLong() - total
        val safe = refined.meals.mapNotNull { meal ->
            val n = nutrition(meal)
            val kcal = n.calories ?: return@mapNotNull null
            // A preview can leave some slots unfilled. Do not promise that the entire goal
            // is met, or offer a portion that exceeds the remaining known budget.
            if (!known(n) || kcal <= 0 || kcal > budget + 25L) return@mapNotNull null
            budget -= kcal
            meal.copy(calories = kcal)
        }.take(3)
        return if (safe.isEmpty()) Preview(emptyList(), "Brak dopasowanych porcji w odpowiednich kategoriach.")
            else Preview(safe)
    }
}
