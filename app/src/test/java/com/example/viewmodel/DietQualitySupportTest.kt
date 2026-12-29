package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DietQualitySupportTest {
    private val day = LocalDate.parse("2026-12-28")
    private fun recipe(id: Long, protein: Int, ingredients: String = "") =
        RecipeEntity(id = id, title = "Danie $id", description = "", ingredients = ingredients,
            instructions = "", calories = 300, protein = protein, carbs = 25, fat = 10, category = "Obiad")
    private fun meal(id: Long, source: RecipeEntity, slot: String, eaten: Boolean = false,
        servings: Float = 1f, date: LocalDate = day) =
        MealPlanEntity(id = id, dayOfWeek = date.toString(), mealType = slot,
            recipeId = source.id, recipeTitle = source.title, servings = servings, calories = source.calories,
            isCompleted = eaten, completedDate = if (eaten) date.toString() else null)

    @Test fun wholeMealCombinesSameCategoryAndScalesPortionsWithoutCountingPlannedAsEaten() {
        val breakfast = recipe(1, 20)
        val extra = recipe(2, 10)
        val lunch = recipe(3, 30)
        val report = DietQualitySupport.assess(day, listOf(
            meal(10, breakfast, "Breakfast", true, servings = .5f),
            meal(11, extra, "Śniadanie", false),
            meal(12, lunch, "Lunch", true),
            meal(13, lunch, "Kolacja", true, date = day.minusDays(1))),
            listOf(breakfast, extra, lunch), emptyList(), 100)!!
        assertEquals(2, report.meals.size)
        val slot = report.meals.first()
        assertEquals("Śniadanie", slot.category)
        assertEquals(2, slot.components)
        assertEquals(1, slot.eatenComponents)
        assertEquals(20, slot.protein)
        assertEquals(10, slot.eatenProtein)
        assertFalse(slot.finished)
        assertEquals(40, report.eatenProtein)
        assertEquals(50, report.recordedProtein)
        assertTrue(report.advice.contains("50/100"))
        assertTrue(report.advice.contains("Śniadanie"))
        assertEquals(0, report.fiberKnownMeals)
    }

    @Test fun perMealIngredientExtrasUseSavedQuantityInsteadOfOriginalRecipeTotals() {
        val base = recipe(1, 10, "Bazowy składnik — 100 g")
        val structural = RecipeIngredientEntity(id = 7, recipeId = base.id, foodName = "Bazowy składnik",
            quantity = 100f, grams = 100f, unit = "g", caloriesPer100g = 300f, proteinPer100g = 10f,
            carbsPer100g = 25f, fatPer100g = 10f)
        val extra = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
            mealPlanId = 10, originalIngredientName = IngredientSubstitutionSupport.EXTRA_PREFIX + "test",
            originalBaseQuantity = 0f, originalUnit = "g",
            candidate = SubstituteCandidate("Nowy składnik", caloriesPer100g = 100f, proteinPer100g = 20f,
                carbsPer100g = 2f, fatPer100g = 1f),
            baseQuantityPerServing = 50f, unit = "g"
        )
        val report = DietQualitySupport.assess(day, listOf(meal(10, base, "Obiad", true)),
            listOf(base), listOf(structural, extra), 100)!!
        assertEquals(20, report.meals.single().eatenProtein)
        assertEquals(20, report.recordedProtein)
    }

    @Test fun missingOrAmbiguousRecordsAreNotZerosAndSuppressGoalAdvice() {
        val known = recipe(1, 20)
        val absent = recipe(2, 10)
        val missing = meal(11, absent, "Śniadanie", true)
        val wrongDate = meal(12, known, "Obiad", true).copy(completedDate = day.minusDays(1).toString())
        val report = DietQualitySupport.assess(day, listOf(meal(10, known, "Śniadanie", true),
            missing, wrongDate), listOf(known), emptyList(), 100)!!
        assertNull(report.meals.first().protein)
        assertNull(report.meals.first().eatenProtein)
        assertNull(report.recordedProtein)
        assertNull(report.eatenProtein)
        assertEquals(0, report.completeMeals)
        assertTrue(report.advice.contains("Śniadanie"))
        assertFalse(report.advice.contains("/100"))
    }

    @Test fun highConcentrationIsQualifiedOnlyAfterKnownTotalMeetsGoal() {
        val b = recipe(1, 5)
        val l = recipe(2, 80)
        val d = recipe(3, 15)
        val meals = listOf(meal(10, b, "Śniadanie"), meal(11, l, "Obiad"), meal(12, d, "Kolacja"))
        val report = DietQualitySupport.assess(day, meals, listOf(b, l, d), emptyList(), 90)!!
        assertTrue(report.advice.contains("Obiad"))
        assertTrue(report.advice.contains("Śniadanie"))
        assertNotNull(report.recordedProtein)
        assertEquals(100, report.recordedProtein)
        assertEquals(0, report.eatenProtein)
        val unmet = DietQualitySupport.assess(day, meals, listOf(b, l, d), emptyList(), 120)!!
        assertTrue(unmet.advice.contains("100/120"))
        assertFalse(unmet.advice.contains("Większość"))
    }

    @Test fun produceGramsAreOnlyContextAndNeverImputedAsFiber() {
        val r = recipe(1, 12, "Jabłko — 150 g")
        val report = DietQualitySupport.assess(day, listOf(meal(10, r, "Śniadanie", true),
            meal(11, r, "Kolacja")), listOf(r), emptyList(), null)!!
        assertEquals(150, report.produceGrams)
        assertEquals(1, report.produceKnownEntries)
        assertEquals(1, report.produceEntries)
        assertEquals(2, report.fiberKnownMeals)
        assertEquals(3.6, report.fiberEaten.referenceGrams!!, .001)
        assertEquals(7.2, report.fiberRecorded.referenceGrams!!, .001)
        assertNull(report.fiberRecorded.labelGrams)
        assertTrue(report.advice.contains("błonnika"))
    }

    @Test fun dietBreakAndEmptyDayDoNotGenerateDietAdvice() {
        val r = recipe(1, 12)
        assertNull(DietQualitySupport.assess(day, listOf(meal(10, r, "Śniadanie")), listOf(r),
            emptyList(), 100, paused = true))
        assertNull(DietQualitySupport.assess(day, listOf(meal(10, r, "Śniadanie", date = day.minusDays(1))),
            listOf(r), emptyList(), 100))
    }
}
