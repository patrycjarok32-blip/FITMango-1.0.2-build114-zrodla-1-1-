package com.example.viewmodel

import kotlin.math.abs
import kotlin.math.ceil

/** Read-only, deterministic portion suggestions; the caller controls eligibility and persistence. */
internal object DayMealRebalance {
    data class Nutrition(
        val kcal: Double,
        val protein: Double? = null,
        val carbs: Double? = null,
        val fat: Double? = null,
    )

    /** Nutrition for the current whole meal at [portions], not per serving. */
    data class Meal(val id: Long, val portions: Float, val nutrition: Nutrition)

    data class Change(
        val id: Long,
        val beforePortions: Float,
        val afterPortions: Float,
        val before: Nutrition,
        val after: Nutrition,
    )

    data class Preview(val before: Nutrition, val after: Nutrition, val changes: List<Change>)

    private const val MIN_INDEX = -10
    private const val MAX_INDEX = 10
    private const val STEP = .025
    private const val MIN_MEANINGFUL_KCAL = 5.0
    private const val MIN_MEANINGFUL_MACRO_SCORE = .02
    private const val EPSILON = 1e-6

    private operator fun Nutrition.plus(rhs: Nutrition) = Nutrition(
        kcal + rhs.kcal,
        both(protein, rhs.protein, Double::plus),
        both(carbs, rhs.carbs, Double::plus),
        both(fat, rhs.fat, Double::plus),
    )

    private fun both(a: Double?, b: Double?, combine: (Double, Double) -> Double): Double? =
        if (a == null || b == null) null else combine(a, b)

    private fun Nutrition.scale(ratio: Double) = Nutrition(
        kcal * ratio, protein?.times(ratio), carbs?.times(ratio), fat?.times(ratio),
    )

    private fun Nutrition.hasCalories() = kcal.isFinite() && kcal >= 0.0
    private fun Nutrition.withKnownMacros() = copy(
        protein = protein?.takeIf { it.isFinite() && it >= 0.0 },
        carbs = carbs?.takeIf { it.isFinite() && it >= 0.0 },
        fat = fat?.takeIf { it.isFinite() && it >= 0.0 },
    )

    private fun macroError(nutrition: Nutrition, goal: Nutrition): Double {
        fun distance(value: Double?, target: Double?) =
            if (value == null || target == null || target <= 0.0) 0.0 else abs(value - target) / target
        return distance(nutrition.protein, goal.protein) + distance(nutrition.carbs, goal.carbs) +
            distance(nutrition.fat, goal.fat)
    }

    private data class Score(val kcalError: Double, val macros: Double, val portionChange: Int) {
        // Treat tiny calorie differences as equivalent so a practical macro improvement can win.
        private val band get() = ceil((kcalError - EPSILON) / MIN_MEANINGFUL_KCAL).coerceAtLeast(0.0)
        fun betterThan(rhs: Score): Boolean = when {
            band != rhs.band -> band < rhs.band
            abs(macros - rhs.macros) > EPSILON -> macros < rhs.macros
            abs(kcalError - rhs.kcalError) > EPSILON -> kcalError < rhs.kcalError
            else -> portionChange < rhs.portionChange
        }
    }

    fun plan(fixed: List<Nutrition>, selected: List<Meal>, target: Nutrition): Preview? {
        if (!target.hasCalories() || target.kcal <= 0.0 || selected.isEmpty() ||
            selected.size > 32 || selected.map { it.id }.distinct().size != selected.size ||
            fixed.any { !it.hasCalories() } ||
            selected.any { !it.nutrition.hasCalories() || it.nutrition.kcal <= 0.0 ||
                !it.portions.isFinite() || it.portions <= 0f }
        ) return null

        val goal = target.withKnownMacros()
        val meals = selected.sortedBy { it.id }.map { it.copy(nutrition = it.nutrition.withKnownMacros()) }
        val unchanged = Nutrition(0.0, 0.0, 0.0, 0.0)
        val fixedTotal = fixed.fold(unchanged) { total, row -> total + row.withKnownMacros() }
        val before = meals.fold(fixedTotal) { total, meal -> total + meal.nutrition }
        if (!before.kcal.isFinite() || fixedTotal.kcal >= goal.kcal) return null

        val indices = IntArray(meals.size)
        // Precompute totals for all discrete portion choices using the precise stored portion Float.
        val scaled = meals.map { meal ->
            (MIN_INDEX..MAX_INDEX).map { index ->
                val portion = (meal.portions.toDouble() * (1.0 + index * STEP)).toFloat()
                if (portion.isFinite() && portion > 0f) {
                    portion to meal.nutrition.scale(portion.toDouble() / meal.portions)
                } else meal.portions to meal.nutrition
            }
        }
        fun nutrition() = indices.indices.fold(fixedTotal) { total, i ->
            total + scaled[i][indices[i] - MIN_INDEX].second
        }
        fun score(n: Nutrition) = Score(abs(n.kcal - goal.kcal), macroError(n, goal), indices.sumOf { abs(it) })
        val old = score(before)
        var best = old

        fun acceptable(candidate: Score) =
            candidate.kcalError <= old.kcalError + EPSILON && candidate.betterThan(best)

        repeat(3) {
            for (i in indices.indices) {
                var winner = indices[i]
                for (index in MIN_INDEX..MAX_INDEX) {
                    indices[i] = index
                    val candidate = score(nutrition())
                    if (acceptable(candidate)) {
                        best = candidate
                        winner = index
                    }
                }
                indices[i] = winner
            }
        }
        // Two coordinated moves can trade portions between meals with different macros while
        // keeping total calories similar, which independent moves alone may never achieve.
        if (meals.size <= 12 && goal.let { it.protein != null || it.carbs != null || it.fat != null }) {
            for (i in indices.indices) for (j in i + 1 until indices.size) {
                var first = indices[i]
                var second = indices[j]
                for (a in MIN_INDEX..MAX_INDEX) for (b in MIN_INDEX..MAX_INDEX) {
                    indices[i] = a
                    indices[j] = b
                    val candidate = score(nutrition())
                    if (acceptable(candidate)) {
                        best = candidate
                        first = a
                        second = b
                    }
                }
                indices[i] = first
                indices[j] = second
            }
        }
        if (old.kcalError - best.kcalError < MIN_MEANINGFUL_KCAL - EPSILON &&
            old.macros - best.macros < MIN_MEANINGFUL_MACRO_SCORE - EPSILON
        ) return null

        val changes = meals.mapIndexedNotNull { i, meal ->
            val (newPortions, after) = scaled[i][indices[i] - MIN_INDEX]
            if (newPortions == meal.portions) null else Change(meal.id, meal.portions, newPortions, meal.nutrition, after)
        }
        return changes.takeIf { it.isNotEmpty() }?.let { Preview(before, nutrition(), it) }
    }
}
