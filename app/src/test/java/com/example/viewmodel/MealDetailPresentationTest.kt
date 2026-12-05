package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealDetailPresentationTest {
    @Test fun ignoresUnrelatedRowsWithoutChangingReplacementNutrition() {
        val recipe = RecipeEntity(5, "Owsianka", "", "Płatki owsiane — 50 g", "", 190, 7, 30, 4, "Śniadanie")
        val meal = MealPlanEntity(42, "2026-12-05", "Śniadanie", recipe.id, recipe.title, 1f, 190)
        val base = RecipeIngredientEntity(recipeId = recipe.id, foodName = "Płatki owsiane", quantity = 50f, grams = 50f)
        val replacement = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(0L, meal.id,
            "Płatki owsiane", 50f, "g",
            SubstituteCandidate("Płatki ryżowe", caloriesPer100g = 370f, proteinPer100g = 7f, carbsPer100g = 80f, fatPer100g = 2f),
            60f, "g")
        val other = (100L..150L).map { base.copy(recipeId = it) }
        val rows = listOf(base, replacement) + other
        val projected = MealDetailPresentation.build(meal, recipe, rows)
        assertEquals(listOf(base, replacement), projected.scopedRows)
        assertEquals(IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, rows), projected.nutrition)
        val ingredient = projected.ingredients.single()
        assertEquals("Płatki ryżowe", ingredient.ingredientName)
        assertEquals(60.0, requireNotNull(projected.quantityInBaseUnit[ingredient]).toDouble(), 0.001)
        assertTrue(projected.energyLabels[ingredient].orEmpty().contains("222 kcal"))
    }
}
