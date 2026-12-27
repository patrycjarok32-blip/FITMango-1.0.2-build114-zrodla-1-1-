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
        assertEquals(MangoTipDestination.MEALS, tip?.destination)
        assertTrue(tip!!.text.contains("20 g"))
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

    @Test fun onlyUsefulActionsAreRankedAndNoCardForBalancedPlan() {
        val balanced = MangoTipMeals(1, 2, ScaledMealNutrition(500, 34, 60, 15),
            ScaledMealNutrition(1400, 80, 160, 35))
        assertTrue(MangoTodayTipSupport.recommendations(today, balanced, profile, false,
            SportsData(plans = listOf(plan)), emptyList()).isEmpty())
        val second = SportsData(daily = listOf(ActivityDay(date, sleepMinutes = 300)))
        val tips = MangoTodayTipSupport.recommendations(today, mealPlan, profile, false, second, emptyList())
        assertEquals(listOf(MangoTipDestination.RECOVERY, MangoTipDestination.MEALS), tips.map { it.destination })
        assertTrue(tips[0].text.contains("5 h"))
        assertTrue(tips[1].text.contains("200 kcal"))
    }

    @Test fun onlyUnresolvedOverlappingWatchImportsTriggerQualityTip() {
        val now = java.time.Instant.parse("2026-12-26T12:00:00Z")
        val zone = java.time.ZoneOffset.UTC
        val type = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        val first = SportSession("a", "Siłowy", "${date}T09:00:00Z", "${date}T09:30:00Z", "Zegarek A", activityType = type)
        val confirmed = first.copy(id = "b", source = "Zegarek B")
        val overlap = confirmed.copy(start = "${date}T09:03:00Z", end = "${date}T09:33:00Z")
        assertFalse(MangoTodayTipSupport.ambiguousWatchOverlap(today, listOf(first, confirmed), now, zone))
        assertTrue(MangoTodayTipSupport.ambiguousWatchOverlap(today, listOf(first, overlap), now, zone))
        assertFalse(MangoTodayTipSupport.ambiguousWatchOverlap(today, listOf(first, overlap.copy(activityType = null)), now, zone))
        val data = SportsData(history = listOf(first, overlap), daily = listOf(ActivityDay(date, sleepMinutes = 300)))
        val tips = MangoTodayTipSupport.recommendations(today, mealPlan, profile, false, data, emptyList(), now, zone)
        assertEquals(listOf(MangoTipDestination.RECOVERY, MangoTipDestination.WATCH_REVIEW, MangoTipDestination.MEALS), tips.map { it.destination })
        val breakTips = MangoTodayTipSupport.recommendations(today, mealPlan, profile, true, data, emptyList(), now, zone)
        assertEquals(listOf(MangoTipDestination.RECOVERY, MangoTipDestination.WATCH_REVIEW), breakTips.map { it.destination })
        assertEquals(2, data.history.size)
    }

    @Test fun planWithoutRemainingMealsDoesNotLabelUnknownFoodAsConsumed() {
        val empty = MangoTipMeals(0, 0, ScaledMealNutrition(0,0,0,0), ScaledMealNutrition(0,0,0,0))
        assertTrue(MangoTodayTipSupport.evaluate(today, empty, profile, false, SportsData(), emptyList())!!
            .text.contains("Nie ma zapisanych posiłków"))
    }
}
