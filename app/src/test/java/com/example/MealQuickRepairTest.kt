package com.example

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MealQuickRepairTest {
    private val recipe = RecipeEntity(id = 21, title = "Próbny posiłek", description = "",
        ingredients = "Produkt próbny A — 90 g", instructions = "", calories = 0, protein = 0,
        carbs = 0, fat = 0, category = "Obiad")
    private val meal = MealPlanEntity(id = 42, recipeId = 21, recipeTitle = recipe.title,
        dayOfWeek = "2026-12-08", mealType = "Obiad", calories = 0, servings = 2f)

    private fun catalog(name: String = "Produkt próbny A", unit: String = "g", calories: Float = 130f) =
        RecipeIngredientEntity(recipeId = 80, foodName = name, unit = unit, quantity = 100f,
            caloriesPer100g = calories, proteinPer100g = 0f, carbsPer100g = 30f, fatPer100g = 1f)

    @Test fun exactSavedMatchUsesExistingAmountAndRequiresSelection() {
        val detail = MealDetailPresentation.build(meal, recipe, emptyList())
        val row = MealRepairSupport.build(detail, listOf(catalog())).single()
        val pick = requireNotNull(row.proposed("", true))
        assertEquals(180f, pick.quantity, 0.001f)
        assertEquals("g", pick.row.unit)
        assertEquals(130f, requireNotNull(pick.candidate.caloriesPer100g), 0.001f)
        assertEquals(0f, requireNotNull(pick.candidate.proteinPer100g), 0.001f)
        assertNull(row.proposed("", false))
    }

    @Test fun conflictingCandidatesOrDifferentUnitsAreNotApplied() {
        val detail = MealDetailPresentation.build(meal, recipe, emptyList())
        assertNull(MealRepairSupport.build(detail, listOf(catalog(), catalog(calories = 200f))).single().proposed("", true))
        assertNull(MealRepairSupport.build(detail, listOf(catalog(unit = "ml"), catalog(name = "Produkt próbny"))).single().proposed("", true))
    }

    @Test fun quantityOnlyKeepsExistingNutritionAndParsesDecimalComma() {
        val detail = MealDetailPresentation.build(meal, recipe, emptyList())
        val item = detail.missing.single()
        val withNoAmount = detail.copy(missingMacros = emptySet(), quantityInBaseUnit = mapOf(item to null))
        val row = MealRepairSupport.build(withNoAmount, listOf(catalog())).single()
        assertNull(row.proposed("", true))
        assertNull(row.proposed("-1", true))
        val pick = requireNotNull(row.proposed("62,5", true))
        assertEquals(62.5f, pick.quantity, 0.001f)
        assertEquals(row.existing, pick.candidate)
        assertNull(row.suggestion)
    }
}
