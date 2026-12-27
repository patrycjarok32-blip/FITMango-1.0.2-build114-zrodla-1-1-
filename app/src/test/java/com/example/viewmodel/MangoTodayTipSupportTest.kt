package com.example.viewmodel

import com.example.data.UserProfileEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class MangoTodayTipSupportTest {
    private val today = LocalDate.of(2026, 12, 26)
    private val date = today.toString()
    private val profile = UserProfileEntity(targetCalories = 1900, targetProtein = 114)
    private val mealPlan = MangoTipMeals(1, 2,
        ScaledMealNutrition(500, 34, 60, 15),
        ScaledMealNutrition(1200, 60, 160, 35))
    private val plan = SportPlan(date, "PUSH", false,
        listOf(PlannedExercise("Floor press", 3, 10)), sessionId = "push")

    @Test fun actualMealProjectionRespectsDateCompletionAndPortions() {
        val recipe = RecipeEntity(1, "Posiłek", "", "", "", 500, 30, 60, 15, "Obiad")
        val logged = MealPlanEntity(1, date, "Obiad", recipe.id, recipe.title,
            1f, recipe.calories, true, date)
        val future = logged.copy(id = 2, servings = .5f, isCompleted = false, completedDate = null)
        val old = logged.copy(id = 3, dayOfWeek = today.minusDays(1).toString())
        val actual = MangoTodayTipSupport.meals(today, listOf(logged, future, old), listOf(recipe), emptyList())
        assertTrue(actual.isComplete)
        assertEquals(1, actual.loggedCount)
        assertEquals(1, actual.remainingCount)
        assertEquals(500, actual.logged.calories)
        assertEquals(250, actual.remaining.calories)
        assertEquals(15, actual.remaining.protein)
    }

    @Test fun projectionUsesSavedEatenAndPlannedPortionsNotOnlyConsumed() {
        val tip = MangoTodayTipSupport.evaluate(today, mealPlan, profile, false, SportsData(), emptyList())
        assertEquals(MangoTipDestination.MEALS, tip?.destination)
        assertTrue(tip!!.text.contains("20 g"))
        assertFalse(tip.text.contains("80 g"))
    }

    @Test fun noProjectedTargetsWithoutCompleteNutritionOrDuringBreak() {
        val partial = mealPlan.copy(remaining = ScaledMealNutrition(1200, null, 160, 35, isPartial = true))
        val tip = MangoTodayTipSupport.evaluate(today, partial, profile, false, SportsData(), emptyList())
        assertEquals(MangoTipDestination.NUTRITION_FIX, tip?.destination)
        assertFalse(tip!!.text.contains("kcal"))
        assertNull(MangoTodayTipSupport.evaluate(today, partial, profile, true, SportsData(), emptyList()))
        assertNull(MangoTodayTipSupport.evaluate(today, null, profile, false, SportsData(), emptyList()))
        assertNull(MangoTodayTipSupport.evaluate(today, mealPlan, null, false, SportsData(), emptyList()))
    }

    @Test fun currentShortSleepTakesPriorityButStaleDataDoesNotInferFatigue() {
        val tired = SportsData(plans = listOf(plan), daily = listOf(ActivityDay(date, sleepMinutes = 300)))
        assertEquals(MangoTipDestination.RECOVERY,
            MangoTodayTipSupport.evaluate(today, mealPlan, profile, false, tired, emptyList())?.destination)
        val old = tired.copy(daily = listOf(ActivityDay(today.minusDays(1).toString(), sleepMinutes = 300)))
        val tip = MangoTodayTipSupport.evaluate(today, mealPlan, profile, false, old, emptyList())
        assertEquals(MangoTipDestination.SPORT, tip?.destination)
        assertTrue(tip!!.text.contains("PUSH"))
    }

    @Test fun completedSessionIsNotSuggestedAgainAndDietBreakKeepsTrainingTip() {
        val sports = SportsData(plans = listOf(plan))
        val active = WorkoutSessionStore.create(plan, date, 1000)
        val saved = active.copy(ended = 2000)
        val completedTip = MangoTodayTipSupport.evaluate(today, mealPlan, profile, false, sports, listOf(saved))
        assertEquals(MangoTipDestination.MEALS, completedTip?.destination)
        val breakTip = MangoTodayTipSupport.evaluate(today, mealPlan, profile, true, sports, emptyList())
        assertEquals(MangoTipDestination.SPORT, breakTip?.destination)
        assertFalse(breakTip!!.text.contains("kcal"))
        val activeTip = MangoTodayTipSupport.evaluate(today, null, profile, true, sports, listOf(active))
        assertTrue(activeTip!!.text.contains("rozpoczętą"))
    }

    @Test fun planWithoutRemainingMealsDoesNotLabelUnknownFoodAsConsumed() {
        val empty = MangoTipMeals(0, 0, ScaledMealNutrition(0,0,0,0), ScaledMealNutrition(0,0,0,0))
        assertTrue(MangoTodayTipSupport.evaluate(today, empty, profile, false, SportsData(), emptyList())!!
            .text.contains("Nie ma zapisanych posiłków"))
    }
}
