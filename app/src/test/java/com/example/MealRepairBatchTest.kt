package com.example

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.MealRepairBatchSupport
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MealRepairBatchTest {
    private fun recipe(id: Long, ingredients: String) = RecipeEntity(id = id, title = "Przepis $id",
        description = "", ingredients = ingredients, instructions = "", calories = 0,
        protein = 0, carbs = 0, fat = 0, category = "Obiad")
    private fun meal(id: Long, recipe: RecipeEntity, day: String, servings: Float = 1f) =
        MealPlanEntity(id = id, recipeId = recipe.id, recipeTitle = recipe.title, dayOfWeek = day,
            mealType = "Obiad", calories = 0, servings = servings)

    @Test fun previewsAllDatesAndKeepsEachMealsAmount() = runBlocking {
        val orange = recipe(1, "Pomarańcza — 100 g")
        val honey = recipe(2, "Miód — 10 g")
        val unknown = recipe(3, "Produkt XYZ — 100 g")
        val quantity = recipe(4, "Sałata lodowa")
        val meals = listOf(meal(10, orange, "2026-10-01"), meal(11, orange, "2026-12-13", 2f),
            meal(12, honey, "2026-12-09"), meal(13, unknown, "2026-12-09"), meal(14, quantity, "2026-12-09"))
        val batch = MealRepairBatchSupport.preview(listOf(orange, honey, unknown, quantity), meals, emptyList())
        assertEquals(listOf(11L, 12L, 10L), batch.entries.map { it.meal.id })
        assertEquals(listOf(200f, 10f, 100f), batch.entries.map { it.picks.single().quantity })
        assertEquals(2, batch.reviewCount)
    }

    @Test fun savedNutritionIsNotProposedAgain() = runBlocking {
        val honey = recipe(2, "Miód — 10 g")
        val known = RecipeIngredientEntity(recipeId = honey.id, foodName = "Miód", unit = "g", quantity = 10f,
            caloriesPer100g = 315f, proteinPer100g = .3f, carbsPer100g = 80f, fatPer100g = 0f)
        val batch = MealRepairBatchSupport.preview(listOf(honey), listOf(meal(20, honey, "2026-12-09")), listOf(known))
        assertTrue(batch.entries.isEmpty())
        assertEquals(0, batch.reviewCount)
    }
}
