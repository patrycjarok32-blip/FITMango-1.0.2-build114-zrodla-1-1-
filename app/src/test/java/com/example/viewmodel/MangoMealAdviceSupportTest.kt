package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.UserProfileEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MangoMealAdviceSupportTest {
    private val today = LocalDate.parse("2026-12-27")
    private val date = today.toString()
    private val profile = UserProfileEntity(targetCalories = 1200, targetProtein = 80, targetCarbs = 120, targetFat = 40)
    private fun recipe(id: Long, name: String, slot: String = "Kolacja", favorite: Boolean = false) =
        RecipeEntity(id, name, "", "Ryż, fasola", "", 400, 30, 50, 12, slot, isFavorite = favorite)
    private val breakfast = recipe(1, "Śniadanie z fasolą", "Śniadanie")
    private val meal = MealPlanEntity(id = 4, dayOfWeek = date, mealType = "Śniadanie", recipeId = breakfast.id,
        recipeTitle = breakfast.title, calories = 600, servings = 1.5f, isCompleted = true, completedDate = date)
    @Test fun previewRespectsRealPortionsOccupiedSlotsAndMealCategory() {
        val ordinary = recipe(2, "Ryż z fasolą")
        val favorite = recipe(3, "Fasola z ryżem", favorite = true)
        val wrong = recipe(4, "Inny obiad", "Obiad", true)
        val product = recipe(5, "Sam ryż", favorite = true).copy(source = QuickUseSupport.PRODUCT_SOURCE, ingredients = "Ryż")
        val result = MangoMealAdviceSupport.preview(today, 21, listOf(breakfast, ordinary, favorite, wrong, product),
            listOf(meal), emptyList(), profile, false)
        assertEquals(1, result.meals.size)
        val proposed = result.meals.single()
        assertEquals("Kolacja", proposed.mealType)
        assertEquals(favorite.id, proposed.recipeId)
        assertEquals(1.5f, proposed.servings, .001f)
        assertEquals(600, proposed.calories)
        assertEquals(600, meal.calories)
        assertTrue(meal.isCompleted)
        assertFalse(proposed.isCompleted)
    }

    @Test fun personalizationUsesDistinctCompletedDaysNotPlannedOrFutureMeals() {
        val a = recipe(1, "A")
        val b = recipe(2, "B", favorite = true)
        fun row(day: LocalDate, id: Long, eaten: Boolean) = meal.copy(id = id, recipeId = a.id,
            dayOfWeek = day.toString(), completedDate = day.toString().takeIf { eaten }, isCompleted = eaten)
        val history = listOf(row(today.minusDays(20), 2L, true), row(today.minusDays(20), 3L, true),
            row(today.minusDays(18), 4L, true), row(today.minusDays(17), 5L, false),
            row(today.plusDays(1), 6L, true), row(today.minusDays(61), 7L, true))
        val bonus = MangoMealAdviceSupport.preferenceBonus(today, listOf(a, b), history)
        assertEquals(4, bonus[a.id])
        assertEquals(6, bonus[b.id])
    }

    @Test fun noCalorieAdviceOnBreakUnknownNutritionOrFilledBudget() {
        val recipes = listOf(breakfast, recipe(2, "Kolacja"))
        assertTrue(MangoMealAdviceSupport.preview(today, 21, recipes, listOf(meal), emptyList(), profile, true).meals.isEmpty())
        val incomplete = meal.copy(recipeId = 999, recipeTitle = "Brak przepisu")
        assertTrue(MangoMealAdviceSupport.preview(today, 21, recipes, listOf(incomplete), emptyList(), profile, false).meals.isEmpty())
        assertTrue(MangoMealAdviceSupport.preview(today, 21, recipes, listOf(meal.copy(servings = 3f, calories = 1200)),
            emptyList(), profile, false).meals.isEmpty())
    }
}
