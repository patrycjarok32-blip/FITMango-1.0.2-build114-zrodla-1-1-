package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class TrainingWeekMealsTest {
    private val monday = LocalDate.parse("2026-12-07")
    private val saturday = monday.plusDays(5)
    private val sunday = monday.plusDays(6)
    private val rice = recipe(1, "Ryż z owocami", carbs = 75, protein = 10)
    private val fish = recipe(2, "Ryba z warzywami", carbs = 20, protein = 55)
    private val run = SportPlan(saturday.toString(), "Long Run", false, category = "Cardio", targetMinutes = 90)
    private val strength = SportPlan(sunday.toString(), "Siła", false, category = "Siłowy")

    @Test fun movingRunRefreshesOnlySourceAndDestinationWithNoCrossDayReshuffle() {
        val library = listOf(rice, fish)
        val old = TrainingWeekMeals.project(monday, monday, listOf(run, strength), emptyList(), library, null)
        assertEquals(rice, old.days[5].suggestions.single().recipe)
        assertEquals(fish, old.days[6].suggestions.single().recipe)

        val moved = run.copy(date = sunday.toString())
        val updated = TrainingWeekMeals.project(sunday, monday, listOf(moved, strength), emptyList(), library.reversed(), null, previous = old)
        repeat(5) { assertSame(old.days[it], updated.days[it]) }
        assertNotSame(old.days[5], updated.days[5])
        assertNotSame(old.days[6], updated.days[6])
        assertEquals(TrainingWeekMeals.Focus.REGULAR, updated.days[5].focus)
        assertEquals(TrainingWeekMeals.Focus.MIXED, updated.days[6].focus)
        assertEquals(rice, updated.days[6].suggestions.single().recipe)
        assertEquals(updated, TrainingWeekMeals.project(sunday, monday, listOf(moved, strength), emptyList(), library, null))
    }

    @Test fun neverSuggestsOverExistingMealsOrOnClosedDays() {
        val tomorrow = monday.plusDays(1)
        val saved = MealPlanEntity(id = 9, dayOfWeek = saturday.toString(), mealType = "Lunch",
            recipeId = 99, recipeTitle = "Mój obiad", calories = 500, servings = .5f)
        val week = TrainingWeekMeals.project(monday, tomorrow, listOf(run), listOf(saved), listOf(rice, fish), 2000,
            closedDates = setOf(sunday.toString()))
        assertTrue(week.days.first().closed)
        assertTrue(week.days.last().closed)
        assertTrue(week.days[5].suggestions.isEmpty())
        assertEquals(saved, week.days[5].saved.single())
        assertTrue(week.days[1].suggestions.isNotEmpty())
    }

    @Test fun choosesOnlyLibraryRecipesFromTheRightCategoryAndNeverReusesUndatedMeals() {
        val missing = rice.copy(id = 0)
        val product = fish.copy(id = 3, category = "Przekąska", source = "Etykieta produktu")
        val breakfast = rice.copy(id = 4, category = "Breakfast")
        val undated = MealPlanEntity(id = 2, dayOfWeek = "Poniedziałek", mealType = "Śniadanie",
            recipeTitle = "Bez tygodnia", calories = 350)
        val week = TrainingWeekMeals.project(monday, monday, emptyList(), listOf(undated), listOf(missing, product, breakfast), null)
        assertTrue(week.days.all { it.suggestions.single().slot == "Śniadanie" && it.suggestions.single().recipe.id == 4L })
        assertTrue(week.days.all { it.saved.isEmpty() })
    }

    private fun recipe(id: Long, title: String, carbs: Int, protein: Int) = RecipeEntity(
        id = id, title = title, description = "", ingredients = "50 g", instructions = "Ugotuj.",
        calories = 400, protein = protein, carbs = carbs, fat = 5, category = "Obiad")
}
