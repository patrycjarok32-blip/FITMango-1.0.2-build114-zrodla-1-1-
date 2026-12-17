package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import java.time.LocalDate
import kotlin.math.roundToInt

internal object DayMealRebalanceWorkflow {
    const val DIARY_SOURCE = "Posiłek spoza planu"

    data class PortionIngredient(val name: String, val quantity: Double, val unit: String)
    data class Entry(val meal: MealPlanEntity, val nutrition: DayMealRebalance.Nutrition, val adjustable: Boolean,
        val ingredients: List<PortionIngredient> = emptyList())
    data class Day(val date: LocalDate, val rows: List<Entry>, val goal: DayMealRebalance.Nutrition?) {
        val before get() = sum(rows.map { it.nutrition })
        val eligible get() = rows.filter { it.adjustable }
        fun preview(selected: Set<Long>): DayMealRebalance.Preview? {
            val picked = eligible.filter { it.meal.id in selected }
            if (picked.size != selected.size) return null
            return DayMealRebalance.plan(rows.filterNot { it.meal.id in selected }.map { it.nutrition },
                picked.map { DayMealRebalance.Meal(it.meal.id, it.meal.servings, it.nutrition) },
                goal ?: return null)
        }
    }

    fun sum(rows: List<DayMealRebalance.Nutrition>): DayMealRebalance.Nutrition {
        fun macro(read: (DayMealRebalance.Nutrition) -> Double?): Double? =
            if (rows.any { read(it) == null }) null else rows.sumOf { read(it) ?: 0.0 }
        return DayMealRebalance.Nutrition(rows.sumOf { it.kcal }, macro { it.protein }, macro { it.carbs }, macro { it.fat })
    }

    fun editable(meal: MealPlanEntity, recipe: RecipeEntity?, nutrition: DayMealRebalance.Nutrition): Boolean =
        !meal.isCompleted && meal.completedDate == null && meal.completedAtMillis == null &&
            recipe != null && recipe.source != DIARY_SOURCE &&
            meal.servings.isFinite() && meal.servings > 0f && meal.servings <= 800f &&
            nutrition.kcal.isFinite() && nutrition.kcal > 0

    fun newDiaryRecipe(title: String, kcal: Int, protein: Int?, carbs: Int?, fat: Int?): RecipeEntity {
        require(title.trim().length in 1..120 && kcal in 1..10000 &&
            listOfNotNull(protein, carbs, fat).all { it in 0..1000 }) { "Sprawdź nazwę, kalorie i makro posiłku." }
        val record = listOf(protein, carbs, fat).joinToString(";") { it?.toString() ?: "?" }
        return RecipeEntity(title = title.trim(), calories = kcal, protein = protein ?: 0, carbs = carbs ?: 0,
            fat = fat ?: 0, category = "Wpis dziennika", source = DIARY_SOURCE, imageUrl = "",
            description = "Makro wpisu: $record", ingredients = "", instructions = "")
    }

    fun diaryNutrition(recipe: RecipeEntity, servings: Float): ScaledMealNutrition {
        val parts = recipe.description.substringAfter("Makro wpisu: ", "").lineSequence().firstOrNull()
            .orEmpty().split(';')
        fun value(index: Int) = parts.getOrNull(index)?.toIntOrNull()?.takeIf { it >= 0 }?.let { (it * servings).roundToInt() }
        return ScaledMealNutrition((recipe.calories * servings).roundToInt(), value(0), value(1), value(2),
            "Zapisane wartości zjedzonego posiłku.", isPartial = listOf(value(0), value(1), value(2)).any { it == null })
    }
}
