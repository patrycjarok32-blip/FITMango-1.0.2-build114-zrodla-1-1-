package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test

class IngredientSwapNutritionPreviewTest {
    private val recipe = RecipeEntity(
        id = 3L, title = "Przepis", description = "Porcje: 6",
        ingredients = "Produkt źródłowy — 600 g", instructions = "", calories = 300,
        protein = 20, carbs = 50, fat = 5, category = "Obiad", source = "Cookidoo",
    )
    private val meal = MealPlanEntity(
        id = 8L, dayOfWeek = "2026-12-06", mealType = "Obiad", recipeId = recipe.id,
        recipeTitle = recipe.title, servings = 0.5f, calories = 150,
    )
    private val replacement = SubstituteCandidate("Zamiennik testowy", caloriesPer100g = 100f,
        proteinPer100g = 32f, carbsPer100g = 4f, fatPer100g = 1f)

    @Test fun bothScopesPreviewTheActualHalfPortionInABatchRecipeWithoutMutatingInputs() {
        val before = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, emptyList())
        for (saveToRecipe in listOf(false, true)) {
            val after = MealChangePreview.calculate(meal, recipe, emptyList(), "Produkt źródłowy — 50 g",
                replacement, 70f, "g", saveToRecipe)
            assertEquals(70, after.calories)
            assertEquals(22, after.protein)
            val preview = IngredientSwapNutritionPreview(before, after)
            assertEquals("−80 kcal", preview.deltaLabel(preview.caloriesChange, "kcal"))
            assertEquals("+12 g", preview.deltaLabel(preview.proteinChange, "g"))
            assertFalse(preview.hasIncompleteData)
        }
        assertEquals("Produkt źródłowy — 600 g", recipe.ingredients)
        assertEquals(0.5f, meal.servings, 0f)
    }

    @Test fun partialTotalsAreNotPresentedAsARealDelta() {
        val before = ScaledMealNutrition(150, 10, 25, 3)
        val after = ScaledMealNutrition(70, null, 3, 1, isPartial = true)
        val preview = IngredientSwapNutritionPreview(before, after)
        assertNull(preview.caloriesChange)
        assertNull(preview.proteinChange)
        assertEquals("brak pełnych danych", preview.deltaLabel(preview.proteinChange, "g"))
        assertTrue(preview.hasIncompleteData)
    }
}
