package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.time.LocalDate
import kotlin.math.roundToInt

internal data class RecentMealRepeat(val meal: MealPlanEntity, val date: LocalDate, val slot: String)

internal object RecentMealRepeatSupport {
    private val slots = MealPlannerSupport.MEAL_CATEGORIES.map { it.canonicalName }

    fun suggestions(
        meals: List<MealPlanEntity>,
        recipeIds: Set<Long>,
        today: LocalDate
    ): List<RecentMealRepeat> {
        val occupied = meals.asSequence()
            .filter { MealPlannerSupport.parsePlanDate(it.dayOfWeek) == today ||
                (it.isCompleted && MealPlannerSupport.parsePlanDate(it.completedDate.orEmpty()) == today) }
            .map { MealPlannerSupport.normalizeMealType(it.mealType) }.toSet()
        val recent = meals.mapNotNull { meal ->
            val slot = MealPlannerSupport.normalizeMealType(meal.mealType)
            if (slot !in slots || slot in occupied || meal.id <= 0 || meal.recipeId !in recipeIds ||
                meal.recipeTitle.isBlank() || !validServings(meal.servings)) return@mapNotNull null
            // A weekday-only legacy plan is not evidence of a past meal without its completion date.
            val date = MealPlannerSupport.parsePlanDate(meal.dayOfWeek)
                ?: meal.completedDate?.takeIf { meal.isCompleted }?.let(MealPlannerSupport::parsePlanDate)
                    ?.takeIf { MealPlannerSupport.dateForDay(meal.dayOfWeek, it) == it }
                ?: return@mapNotNull null
            if (date < today.minusDays(7) || date >= today) return@mapNotNull null
            RecentMealRepeat(meal, date, slot)
        }
        val bySlot = recent.sortedWith(
            compareByDescending<RecentMealRepeat> { it.date }
                .thenByDescending { it.meal.isCompleted && it.meal.completedDate == it.date.toString() }
                .thenByDescending { it.meal.id }
        ).distinctBy { it.slot }.associateBy { it.slot }
        return slots.mapNotNull(bySlot::get)
    }

    fun validServings(amount: Float): Boolean = amount.isFinite() && amount in .01f..1000f

    fun parseServings(value: String): Float? =
        value.trim().replace(',', '.').toFloatOrNull()?.takeIf(::validServings)

    fun entry(source: RecentMealRepeat, recipe: RecipeEntity, ingredients: List<RecipeIngredientEntity>,
        today: LocalDate, servings: Float): SavedMealEntry {
        require(validServings(servings)) { "Podaj prawidłową liczbę porcji." }
        require(source.meal.recipeId == recipe.id && source.slot in slots && source.date < today)
        val ratio = servings / source.meal.servings
        // If the recipe has no nutrition, the stored meal total is a fallback for its old serving size.
        val meal = source.meal.copy(servings = servings,
            calories = (source.meal.calories.toDouble() * ratio).coerceIn(0.0, Int.MAX_VALUE.toDouble()).roundToInt())
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, ingredients)
        // The overrides store ingredient amounts per recipe serving, so their base quantities
        // stay unchanged. A prepared batch's recorded gram weight is for the whole meal.
        val overrides = ingredients.filter { it.recipeId == -source.meal.id }.mapNotNull { row ->
            if (row.foodName != MealConvenienceSupport.BATCH_WEIGHT) row
            else (row.grams * ratio).takeIf { it.isFinite() && it > 0f }?.let { grams ->
                row.copy(grams = grams, quantity = grams)
            }
        }
        return SavedMealEntry(
            QuickUseSupport.freshCopy(meal, today.toString(), source.slot)
                .copy(recipeTitle = recipe.title, calories = nutrition.calories ?: 0),
            overrides
        )
    }
}
