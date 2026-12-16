package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RecipePortionSupportTest {
    private val stew = RecipeEntity(id = 1, title = "Gulasz drobiowy",
        description = "Porcje: 6 porcji\nWartości odżywcze podane w źródle.",
        ingredients = "Pierś z kurczaka — 800 g\nFasola cannellini — 480 g\nSól — 1 łyżeczka",
        instructions = "", calories = 420, protein = 32, carbs = 20, fat = 18,
        category = "Obiad", source = "https://cookidoo.pl/recipes/recipe/pl-PL/r123")
    private val meal = MealPlanEntity(id = 9, dayOfWeek = "2026-12-05", mealType = "Obiad",
        recipeId = stew.id, recipeTitle = stew.title, servings = 1f, calories = 420)

    @Test fun countsTwoOfFourteenPancakesWithoutMultiplyingByTheBatch() {
        val pancakes = stew.copy(title = "Naleśniki", description = "Porcje: 14 sztuk",
            calories = 186, protein = 7, carbs = 22, fat = 8,
            ingredients = "Mleko — 850 g\nMąka pszenna — 350 g")
        val batch = RecipePortionSupport.cookidooYield(pancakes)
        assertEquals(14f, batch!!, 0f)
        val count = MealPlannerSupport.parseServingInput("2")!!
        val fractionalCount = MealPlannerSupport.parseServingInput("0,143", batch)!!
        assertEquals(2f, count, 0f)
        assertEquals(2.002f, fractionalCount, 0.0001f)
        val chosen = meal.copy(servings = count, calories = 372)
        val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(chosen, pancakes, emptyList())
        assertEquals(372, nutrition.calories)
        val items = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(pancakes, chosen, emptyList())
        assertEquals(50f, items[1].quantityForMeal!!, 0.001f)
    }

    @Test fun editingASmallServingRoundTripsWithoutIncreasingIt() {
        assertEquals(0.143f, MealPlannerSupport.parseServingInput("0,143")!!, 0f)
        assertEquals(0.143f, MealPlannerSupport.parseServingInput("0.143")!!, 0f)
        assertEquals("0,143", MealPlannerSupport.formatServingInput(0.143f))
        assertNull(MealPlannerSupport.parseServingInput("0"))
        assertNull(MealPlannerSupport.parseServingInput("0,1.25"))
        assertNull(MealPlannerSupport.parseServingInput("NaN"))
    }

    @Test fun cookidooBatchIsDividedButPerPortionNutritionIsNot() {
        for (portions in listOf(0.5f, 1f, 2f, 6f)) {
            val portion = meal.copy(servings = portions)
            val items = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(stew, portion, emptyList())
            assertEquals(800f * portions / 6f, items.first().quantityForMeal!!, 0.001f)
            assertEquals(480f * portions / 6f, items[1].quantityForMeal!!, 0.001f)
            val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(portion, stew, emptyList())
            assertEquals((420 * portions).toInt(), nutrition.calories)
            assertEquals((32 * portions).toInt(), nutrition.protein)
        }
    }

    @Test fun mealOnlyReplacementStaysPerPortionAndFallbackRowsAreDivided() {
        val replacement = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(existingId = 0,
            mealPlanId = meal.id, originalIngredientName = "Pierś z kurczaka", originalBaseQuantity = 800f / 6,
            originalUnit = "g", candidate = SubstituteCandidate("Indyk", caloriesPer100g = 100f),
            baseQuantityPerServing = 120f, unit = "g")
        val rows = listOf(replacement, RecipeIngredientEntity(recipeId = stew.id, foodName = "Pierś z kurczaka", quantity = 800f),
            RecipeIngredientEntity(recipeId = stew.id, foodName = "Fasola cannellini", quantity = 480f))
        val items = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
            stew.copy(ingredients = ""), meal.copy(servings = 2f), rows)
        assertEquals("Indyk", items.first().ingredientName)
        assertEquals(240f, items.first().quantityForMeal!!, 0.001f)
        assertEquals(160f, items[1].quantityForMeal!!, 0.001f)
    }

    @Test fun otherSourcesAndUnknownCookidooYieldAreNotRescaled() {
        assertNull(RecipePortionSupport.cookidooYield(stew.copy(description = "Porcje: 4–6 porcji")))
        assertNull(RecipePortionSupport.cookidooYield(stew.copy(source = "App")))
        val ordinary = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(
            stew.copy(source = "App"), meal, emptyList())
        assertEquals(800f, ordinary.first().quantityForMeal!!, 0.001f)
        assertEquals(6f, RecipePortionSupport.batchSize(stew.copy(source = "Cookidoo")), 0f)
    }
}
