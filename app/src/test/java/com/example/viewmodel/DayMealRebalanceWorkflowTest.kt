package com.example.viewmodel

import com.example.data.MealPlanEntity
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DayMealRebalanceWorkflowTest {
    @Test fun ownMealHasKnownCaloriesAndDistinguishesUnknownFromZero() {
        val r = DayMealRebalanceWorkflow.newDiaryRecipe("Zjedzony posiłek", 430, 0, null, 20)
        val meal = MealPlanEntity(id = 1, dayOfWeek = "2026-12-17", mealType = "Obiad", recipeTitle = r.title, calories = 430,
            isCompleted = true, completedDate = "2026-12-17")
        val n = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, r, emptyList())
        assertEquals(430, n.calories)
        assertEquals(0, n.protein)
        assertNull(n.carbs)
        assertEquals(20, n.fat)
        assertTrue(n.isPartial)
        assertFalse(DayMealRebalanceWorkflow.editable(meal, r, DayMealRebalance.Nutrition(430.0)))
    }

    @Test fun completedAndUnselectedRowsCountAsFixedAndCannotBeSelected() {
        val d = LocalDate.parse("2026-12-17")
        fun row(id: Long, kcal: Double, completed: Boolean) =
            DayMealRebalanceWorkflow.Entry(MealPlanEntity(id = id, dayOfWeek = d.toString(),
                mealType = "Obiad", recipeTitle = "Próba", calories = kcal.toInt(), isCompleted = completed),
                DayMealRebalance.Nutrition(kcal, 20.0, 30.0, 10.0), !completed)
        val day = DayMealRebalanceWorkflow.Day(d, listOf(row(1, 700.0, true), row(2, 500.0, false), row(3, 600.0, false)),
            DayMealRebalance.Nutrition(1700.0, 60.0, 90.0, 30.0))
        assertNull(day.preview(setOf(1L, 2L)))
        val preview = requireNotNull(day.preview(setOf(3L)))
        assertEquals(1800.0, preview.before.kcal, .001)
        assertEquals(3L, preview.changes.single().id)
        assertTrue(preview.after.kcal < preview.before.kcal)
    }
}
