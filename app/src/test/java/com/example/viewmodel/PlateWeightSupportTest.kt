package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test

class PlateWeightSupportTest {
    private val recipe = RecipeEntity(id = 1, title = "Gulasz", description = "Porcje: 6 porcji",
        ingredients = "Kurczak — 840 g\nFasola — 480 g\nCebula — 180 g\n2 - 3 szczypty pieprzu",
        instructions = "", category = "Obiad", calories = 360, protein = 32, carbs = 13, fat = 10,
        source = "Cookidoo")
    private val meal = MealPlanEntity(id = 10, dayOfWeek = "2026-12-05", mealType = "Obiad",
        recipeId = recipe.id, recipeTitle = recipe.title, servings = 2f, calories = 720)

    private fun reference(r: RecipeEntity, batch: Float? = null) = PlateWeightSupport.reference(
        meal, r, IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(r, meal, emptyList()),
        emptyList(), batch)

    @Test fun plateOnlyUsesCookidooIngredientEstimateWithoutRequiringTotalWeightInput() {
        val ref = reference(recipe)!!
        assertTrue(ref.estimated)
        assertEquals(250f, ref.gramsPerPortion, 0.001f)
        val servings = MealPlannerSupport.servingsFromGrams(375f, ref.gramsPerPortion)
        assertEquals(1.5f, servings, 0.001f)
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(
            meal.copy(servings = servings), recipe, emptyList())
        assertEquals(540, nutrition.calories)
        assertEquals(48, nutrition.protein)
    }

    @Test fun measuredWeightsTakePriorityAndUnknownMainIngredientsBlockEstimate() {
        val known = QuickUseSupport.withCookedWeight(recipe, 1200f, 6f)
        assertEquals(PlateWeightSupport.Reference(200f, false), reference(known))
        assertEquals(PlateWeightSupport.Reference(210f, false), reference(known, batch = 210f))
        assertNull(reference(recipe.copy(ingredients = recipe.ingredients + "\nBataty")))
    }

    @Test fun savedPlateGramsAreShownOnlyForMatchingCompletedMeal() {
        val row = PlateWeightSupport.row(meal.id, 0L, 375f, PlateWeightSupport.Reference(250f, true))
        assertNull(PlateWeightSupport.entry(meal, listOf(row)))
        assertNull(PlateWeightSupport.entry(meal.copy(isCompleted = true), listOf(row)))
        assertEquals(PlateWeightSupport.Entry(375f, true),
            PlateWeightSupport.entry(meal.copy(isCompleted = true, servings = 1.5f), listOf(row)))
    }
}
