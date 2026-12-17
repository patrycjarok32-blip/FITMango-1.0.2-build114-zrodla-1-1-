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

    @Test fun referenceFoodsFromReportedMealAreReadyTogetherWithoutReplacingPortions() {
        val reported = recipe.copy(ingredients = "Pomarańcza — 120 g\nSałata lodowa — 50 g\nOrzechy włoskie — 20 g\nMiód — 10 g\nSok z cytryny — 15 ml")
        val detail = MealDetailPresentation.build(meal.copy(servings = 1f), reported, emptyList())
        val catalogWithoutValues = listOf(catalog(name = "Pomarańcza").copy(caloriesPer100g = -1f,
            proteinPer100g = -1f, carbsPer100g = -1f, fatPer100g = -1f))
        val picks = MealRepairSupport.build(detail, catalogWithoutValues).mapNotNull { it.proposed("", true) }
        assertEquals(listOf(120f, 50f, 20f, 10f, 15f), picks.map { it.quantity })
        assertTrue(picks.all { it.row.suggestionIsReference })
        assertEquals("ml", picks.last().candidate.defaultUnit)
        assertEquals(22f * (244f / 236.588f), requireNotNull(picks.last().candidate.caloriesPer100g), .001f)
    }

    @Test fun referencesDoNotHideSavedOrBrandSpecificResults() {
        val detail = MealDetailPresentation.build(meal, recipe.copy(ingredients = "Miód — 10 g"), emptyList())
        val row = MealRepairSupport.build(detail, listOf(catalog(name = "Miód", calories = 320f))).single()
        assertEquals(320f, requireNotNull(row.suggestion?.caloriesPer100g), 0.001f)
        assertFalse(row.suggestionIsReference)
        assertNull(MealRepairSupport.build(detail, listOf(catalog(name = "Miód"), catalog(name = "Miód", calories = 200f))).single().suggestion)
        assertNull(MealRepairReferenceFoods.candidate(NutritionRepairTarget("Sok z cytryny z cukrem")))
        assertNull(MealRepairReferenceFoods.candidate(NutritionRepairTarget("Miód", barcode = "1234567890123")))
        assertNull(MealRepairReferenceFoods.candidate(NutritionRepairTarget("Orzechy włoskie", basis = "ml")))
        assertNotNull(MealRepairReferenceFoods.candidate(NutritionRepairTarget("Sałaty lodowej")))
    }
    @Test fun manualRepairDraftNeedsRealQuantityAndKeepsSelectedUnit() {
        val detail = MealDetailPresentation.build(meal, recipe, emptyList())
        val row = MealRepairSupport.build(detail, emptyList()).single()
        val product = SubstituteCandidate("Etykieta", caloriesPer100g = 140f, defaultUnit = "ml")
        assertNull(row.proposedManual(MealRepairSelection(product, 0f, "ml")))
        assertNull(row.proposedManual(MealRepairSelection(product, 25f, "szt.")))
        assertNull(row.proposedManual(MealRepairSelection(product.copy(caloriesPer100g = null), 25f, "ml")))
        val pick = requireNotNull(row.proposedManual(MealRepairSelection(product, 25f, "ml")))
        assertEquals("ml", pick.row.unit)
        assertEquals(25f, pick.quantity, .001f)
        assertEquals(row.ingredient, pick.row.ingredient)
    }

    @Test fun refreshedMealOnlyOffersTheRemainingIngredientAfterDatabaseSave() {
        val two = recipe.copy(ingredients = "Produkt próbny A — 90 g\nProdukt próbny B — 40 g")
        val before = MealDetailPresentation.build(meal, two, emptyList())
        assertEquals(2, MealRepairSupport.build(before, emptyList()).size)
        val saved = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
            mealPlanId = meal.id, originalIngredientName = "Produkt próbny A", originalBaseQuantity = 90f,
            originalUnit = "g", candidate = SubstituteCandidate(name = "Produkt próbny A", caloriesPer100g = 130f,
                proteinPer100g = 2f, carbsPer100g = 20f, fatPer100g = 1f), baseQuantityPerServing = 90f, unit = "g",
        )
        val refreshed = MealDetailPresentation.build(meal, two, listOf(saved))
        val remaining = MealRepairSupport.build(refreshed, emptyList()).single()
        assertEquals("Produkt próbny B", remaining.ingredient.originalIngredientName)
        assertEquals(80f, remaining.amount ?: -1f, .001f)
    }

}
