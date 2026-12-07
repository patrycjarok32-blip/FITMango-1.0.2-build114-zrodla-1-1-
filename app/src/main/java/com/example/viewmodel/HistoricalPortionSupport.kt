package com.example.viewmodel

import com.example.data.MealPlanEntity
import kotlin.math.roundToInt

/** Frozen basis for a consumed entry. A later edit to the recipe is not part of this calculation. */
data class HistoricMealPortion(
    val id: Long,
    val title: String,
    val basisServings: Float,
    val servings: Float,
    val kcal: Int?,
    val protein: Int?,
    val carbs: Int?,
    val fat: Int?,
    val partial: Boolean,
) {
    private fun scaled(value: Int?) = value?.let {
        (it.toDouble() * servings.toDouble() / basisServings.toDouble()).roundToInt()
    }
    val calories get() = scaled(kcal) ?: 0
    val proteinGrams get() = scaled(protein) ?: 0
    val carbGrams get() = scaled(carbs) ?: 0
    val fatGrams get() = scaled(fat) ?: 0
    val label get() = "$title • $calories kcal • ${MealPlannerSupport.formatServingsLabel(servings)}" +
        if (partial) " • niepełne dane" else ""
}

object HistoricalPortionSupport {
    fun captured(row: MealPlanEntity, nutrition: ScaledMealNutrition): HistoricMealPortion {
        val servings = MealPlannerSupport.safeServings(row.servings)
        return HistoricMealPortion(row.id, row.recipeTitle, servings, servings, nutrition.calories,
            nutrition.protein, nutrition.carbs, nutrition.fat, nutrition.isPartial)
    }

    /** Never guess from a meal title alone, or substitute a live recipe for a changed archive. */
    fun reliableLegacy(day: HabitDay, candidates: List<HistoricMealPortion>): List<HistoricMealPortion> {
        if (candidates.isEmpty() || candidates.map { it.label }.toSet().size != candidates.size) return emptyList()
        val byLabel = candidates.associateBy { it.label }
        val ordered = day.meals.map { byLabel[it] ?: return emptyList() }
        return ordered.takeIf { it.size == candidates.size && distinctAndConsistent(day, it) }.orEmpty()
    }

    internal fun distinctAndConsistent(day: HabitDay, meals: List<HistoricMealPortion>): Boolean =
        meals.distinctBy { it.id }.size == meals.size && meals.map { it.label } == day.meals &&
            meals.sumOf { it.calories.toLong() } == day.calories.toLong() &&
            meals.sumOf { it.proteinGrams.toLong() } == day.protein.toLong() &&
            meals.sumOf { it.carbGrams.toLong() } == day.carbs.toLong() &&
            meals.sumOf { it.fatGrams.toLong() } == day.fat.toLong() &&
            meals.none { it.partial || it.kcal == null } == day.nutritionComplete

    fun parseServings(text: String): Float? =
        text.trim().replace(',', '.').takeIf { it.matches(Regex("""\d{1,3}(?:\.\d{1,3})?""")) }
            ?.toFloatOrNull()?.takeIf { it in .001f..100f }

    fun adjust(day: HabitDay, entries: List<HistoricMealPortion>, mealId: Long, servings: Float): HabitDay? {
        if (!servings.isFinite() || servings !in .001f..100f || !distinctAndConsistent(day, entries)) return null
        val index = entries.indexOfFirst { it.id == mealId }
        val old = entries.getOrNull(index) ?: return null
        if (old.kcal == null || old.servings == servings) return null
        val changed = old.copy(servings = servings)
        val meals = entries.toMutableList().apply { this[index] = changed }
        val ratio = servings.toDouble() / old.servings
        val produce = day.produce.map { p ->
            if (p.automatic && p.key.startsWith("$mealId:")) {
                val grams = p.grams?.let { (it.toDouble() * ratio).toFloat() }
                if (grams != null && (!grams.isFinite() || grams > 100_000f)) return null
                p.copy(grams = grams, portionScale = servings)
            } else p
        }
        val totals = listOf(meals.sumOf { it.calories.toLong() }, meals.sumOf { it.proteinGrams.toLong() },
            meals.sumOf { it.carbGrams.toLong() }, meals.sumOf { it.fatGrams.toLong() })
        if (totals.any { it !in 0..Int.MAX_VALUE.toLong() }) return null
        return day.copy(calories = totals[0].toInt(), protein = totals[1].toInt(), carbs = totals[2].toInt(),
            fat = totals[3].toInt(), meals = meals.map { it.label }, produce = produce, historicPortions = meals)
    }
}
