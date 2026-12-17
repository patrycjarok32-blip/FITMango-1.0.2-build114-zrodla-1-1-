package com.example.viewmodel

import com.example.viewmodel.DayMealRebalance.Meal
import com.example.viewmodel.DayMealRebalance.Nutrition
import org.junit.Assert.*
import org.junit.Test

class DayMealRebalanceTest {
    @Test fun includesTheAlreadyEatenMealAndOnlyChangesTheSelectedPortions() {
        val fixed = listOf(Nutrition(700.0, 40.0, 70.0, 30.0), Nutrition(550.0, 32.0, 60.0, 20.0))
        val first = Meal(11, 1f, Nutrition(350.0, 24.0, 30.0, 12.0))
        val second = Meal(21, .75f, Nutrition(200.0, 15.0, 20.0, 6.0))
        val target = Nutrition(1700.0, 110.0, 185.0, 65.0)
        val preview = requireNotNull(DayMealRebalance.plan(fixed, listOf(first, second), target))

        assertEquals(1800.0, preview.before.kcal, 1e-6)
        assertEquals(111.0, preview.before.protein!!, 1e-6)
        assertTrue(kotlin.math.abs(preview.after.kcal - 1700.0) <= 5.0)
        assertTrue(preview.changes.all { it.id in listOf(11L, 21L) })
        assertTrue(preview.changes.all { it.afterPortions / it.beforePortions in .75f..1.25f })
        assertEquals(preview, DayMealRebalance.plan(fixed, listOf(second, first), target))
    }

    @Test fun canImproveProteinByTradingPortionsWithoutAddingCalories() {
        val higher = Meal(10, 1f, Nutrition(400.0, 40.0, 20.0, 10.0))
        val lower = Meal(20, 1f, Nutrition(400.0, 10.0, 50.0, 20.0))
        val fixed = listOf(Nutrition(700.0, 40.0, 100.0, 30.0))
        val preview = requireNotNull(DayMealRebalance.plan(fixed, listOf(higher, lower), Nutrition(1500.0, 100.0)))
        assertEquals(1500.0, preview.after.kcal, .01)
        assertTrue(preview.after.protein!! > preview.before.protein!!)
        assertTrue(preview.changes.single { it.id == higher.id }.afterPortions > 1f)
        assertTrue(preview.changes.single { it.id == lower.id }.afterPortions < 1f)
    }

    @Test fun unknownMacroIsNotShownAsZero() {
        val preview = requireNotNull(DayMealRebalance.plan(
            listOf(Nutrition(600.0, null, 50.0)),
            listOf(Meal(1, 1f, Nutrition(600.0, 50.0, Double.NaN, 7.0))),
            Nutrition(1100.0, 100.0, 100.0, 60.0),
        ))
        assertNull(preview.after.protein)
        assertNull(preview.after.carbs)
        assertNull(preview.after.fat)
        // The nearest allowed portion is 0.825: 600 fixed + 600 × 0.825 = 1095 kcal.
        // The stored Float portion introduces a tiny representation error.
        assertEquals(.825f, preview.changes.single().afterPortions, 0f)
        assertEquals(1095.0, preview.after.kcal, 1e-4)
    }

    @Test fun noProposalForUnsafeOrTrivialInputs() {
        val meal = Meal(1, 1f, Nutrition(500.0))
        assertNull(DayMealRebalance.plan(listOf(Nutrition(1700.0)), listOf(meal), Nutrition(1700.0)))
        assertNull(DayMealRebalance.plan(listOf(Nutrition(Double.NaN)), listOf(meal), Nutrition(1700.0)))
        assertNull(DayMealRebalance.plan(emptyList(), listOf(meal, meal), Nutrition(1000.0)))
        assertNull(DayMealRebalance.plan(emptyList(), listOf(meal.copy(portions = 0f)), Nutrition(400.0)))
        assertNull(DayMealRebalance.plan(emptyList(), listOf(meal), Nutrition(501.0)))
        assertNull(DayMealRebalance.plan(emptyList(), emptyList(), Nutrition(1700.0)))
    }
}
