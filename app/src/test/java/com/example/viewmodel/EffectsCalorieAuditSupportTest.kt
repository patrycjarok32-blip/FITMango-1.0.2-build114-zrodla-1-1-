package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class EffectsCalorieAuditSupportTest {
    private val today = LocalDate.parse("2026-06-29")
    private val start = today.minusDays(28)
    private fun day(offset: Long, calories: Int = 2000, target: Int = 2000, complete: Boolean = true) =
        HabitDay(start.plusDays(offset).toString(), calories, 110, 190, 65, 1500, target,
            400, 2500, listOf("Posiłek"), emptyList(), complete)
    private val baseline = (0L..27L).map { day(it) }
    private fun approvals(days: List<HabitDay>) = days.map {
        EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 0.0, "food", !it.nutritionComplete)
    }
    private fun window(breaks: List<DietBreak> = emptyList()) = EffectsActionSupport.build(today, emptyList(),
        emptyList(), baseline, approvals(baseline), null, SportsData(), emptyList(), EffectsSettings(),
        breaks, emptyList(), now = Instant.parse("2026-06-29T12:00:00Z"), zone = ZoneId.of("UTC")).current
    private fun build(days: List<HabitDay> = baseline, confirmations: List<EnergyConfirmation> = approvals(days),
                      meals: List<MealPlanEntity> = emptyList(), ingredients: List<RecipeIngredientEntity> = emptyList(),
                      recipes: List<RecipeEntity> = emptyList()) =
        requireNotNull(EffectsCalorieAuditSupport.build(window(), days, confirmations, meals, ingredients, recipes))
    private fun meal(id: Long, offset: Long, done: Boolean = true, servings: Float = .5f, recipeId: Long = 0L) =
        MealPlanEntity(id = id, dayOfWeek = start.plusDays(offset).toString(), mealType = "Obiad",
            recipeId = recipeId, recipeTitle = "Danie $id", servings = servings, calories = 300,
            isCompleted = done, completedDate = start.plusDays(offset).toString())

    @Test fun pairsOnlySameSavedDayGoalsAndNeverTreatsMissingDaysAsZero() {
        val altered = baseline.mapIndexed { i, d -> when(i) {
            6 -> d.copy(nutritionComplete = false)
            7 -> d.copy(targetCalories = 0)
            8 -> d.copy(calories = 0)
            9 -> d.copy(targetCalories = 1800)
            10 -> d.copy(calories = 2150)
            else -> d
        } }.filterNot { it.date == start.plusDays(3).toString() }
        val approved = approvals(altered).filterNot { it.date == start.plusDays(4).toString() }.map {
            if (it.date == start.plusDays(5).toString()) it.copy(foodFingerprint = "stale") else it
        }
        val report = build(altered, approved)
        assertEquals(28, report.calendarDays)
        assertEquals(6, report.rows.size)
        assertEquals(3, report.missingOrUnconfirmedDays)
        assertEquals(2, report.nutritionIssueDays)
        assertEquals(setOf(EffectsCalorieAuditSupport.Issue.NO_MEALS), report.rows[0].kinds)
        assertEquals(setOf(EffectsCalorieAuditSupport.Issue.NEEDS_APPROVAL), report.rows[1].kinds)
        assertEquals(setOf(EffectsCalorieAuditSupport.Issue.CHANGED_APPROVAL), report.rows[2].kinds)
        val c = report.comparison!!
        assertEquals(22, c.days)
        assertEquals((22.0 * 2000 + 150) / 22, c.meanRecorded, .001)
        assertEquals((22.0 * 2000 - 200) / 22, c.meanTarget, .001)
        assertEquals(350.0 / 22, c.difference, .001)
    }

    @Test fun detectsEstimatedAndInconsistentPortionsWithoutFlaggingMeasuredOrFutureMeals() {
        val meals = listOf(meal(1, 0), meal(2, 1), meal(3, 2), meal(4, 3, done = false), meal(5, 28),
            meal(6, 4).copy(completedDate = start.plusDays(5).toString()))
        val ingredients = listOf(
            PlateWeightSupport.row(1L, 1L, 150f, PlateWeightSupport.Reference(300f, true)),
            PlateWeightSupport.row(2L, 2L, 150f, PlateWeightSupport.Reference(300f, false)),
            PlateWeightSupport.row(3L, 3L, 225f, PlateWeightSupport.Reference(300f, false)),
            PlateWeightSupport.row(4L, 4L, 150f, PlateWeightSupport.Reference(300f, true)),
            PlateWeightSupport.row(5L, 5L, 150f, PlateWeightSupport.Reference(300f, true)),
            PlateWeightSupport.row(6L, 6L, 150f, PlateWeightSupport.Reference(300f, true)))
        val r = build(meals = meals, ingredients = ingredients)
        assertEquals(listOf(start, start.plusDays(2)), r.rows.map { it.date })
        assertEquals(2, r.portionDays)
        assertEquals(setOf(EffectsCalorieAuditSupport.Issue.ESTIMATED_PLATE), r.rows.first().kinds)
        assertEquals(setOf(EffectsCalorieAuditSupport.Issue.INCONSISTENT_PORTION), r.rows.last().kinds)
        assertTrue(r.rows.last().portionDetails.single().contains("Danie 3"))
        assertEquals(26, r.comparison!!.days)
        assertEquals(.5f, meals[2].servings, .0001f)
    }

    @Test fun onlyIncompleteDaySuggestsCheckingCurrentUnresolvedIngredientQuantities() {
        val days = baseline.mapIndexed { i, d -> if (i == 0) d.copy(nutritionComplete = false) else d }
        val recipe = RecipeEntity(id = 99L, title = "Danie", description = "", ingredients = "oliwa\nsól",
            instructions = "", calories = 300, protein = 10, carbs = 40, fat = 10, category = "Lunch")
        val r = build(days, meals = listOf(meal(1, 0, recipeId = 99), meal(2, 1, recipeId = 99)), recipes = listOf(recipe))
        assertEquals(listOf(start), r.rows.map { it.date })
        assertTrue(EffectsCalorieAuditSupport.Issue.UNRESOLVED_QUANTITY in r.rows.single().kinds)
        // The shared ingredient parser title-cases display names. Assert the exact
        // displayed hint, including that the seasoning is not present.
        assertEquals("Danie 1 – w aktualnych składnikach sprawdź ilość: Oliwa", r.rows.single().portionDetails.single())
        assertEquals(27, r.comparison!!.days)
    }

    @Test fun activeBreakHasNoAuditAndResumedStageExcludesPreviousAndPauseDays() {
        val pause = DietBreak(today.minusDays(8), today.minusDays(5))
        val w = window(listOf(pause))
        val r = EffectsCalorieAuditSupport.build(w, baseline, approvals(baseline),
            listOf(meal(1, 21, servings = -1f)), emptyList())!!
        assertEquals(pause.resumes, r.from)
        assertEquals(4, r.calendarDays)
        assertEquals(4, r.comparison!!.days)
        assertTrue(r.rows.isEmpty())
        val active = window(listOf(DietBreak(today.minusDays(1), today.plusDays(1))))
        assertNull(EffectsCalorieAuditSupport.build(active, baseline, approvals(baseline), emptyList(), emptyList()))
    }

    @Test fun noComparableDaysDoNotProduceCalorieDifference() {
        val r = build(days = emptyList(), confirmations = emptyList())
        assertNull(r.comparison)
        assertEquals(28, r.missingOrUnconfirmedDays)
    }
}
