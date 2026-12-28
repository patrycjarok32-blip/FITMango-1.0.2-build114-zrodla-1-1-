package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.time.LocalDate

/**
 * Read-only audit for the same completed, comparable-stage window as the weekly
 * effects report. Missing data is never converted to zero calories, and goals
 * are compared only to the actual day they were saved for. A saved portion
 * can be approximate or internally inconsistent without proving under-reporting.
 */
internal object EffectsCalorieAuditSupport {
    enum class Issue {
        NO_MEALS, NEEDS_APPROVAL, CHANGED_APPROVAL, INCOMPLETE_NUTRITION, NO_POSITIVE_TOTAL,
        ESTIMATED_PLATE, INCONSISTENT_PORTION, UNRESOLVED_QUANTITY, NO_SAVED_TARGET
    }

    data class DayIssue(val date: LocalDate, val kinds: Set<Issue>, val portionDetails: List<String>)
    data class Comparison(val days: Int, val meanRecorded: Double, val meanTarget: Double) {
        val difference: Double get() = meanRecorded - meanTarget
    }
    data class Result(
        val from: LocalDate,
        val through: LocalDate,
        val calendarDays: Int,
        val rows: List<DayIssue>,
        val comparison: Comparison?,
    ) {
        val portionDays: Int get() = rows.count { row ->
            row.kinds.any { it in setOf(Issue.ESTIMATED_PLATE, Issue.INCONSISTENT_PORTION, Issue.UNRESOLVED_QUANTITY) }
        }
        val missingOrUnconfirmedDays: Int get() = rows.count { row ->
            row.kinds.any { it in setOf(Issue.NO_MEALS, Issue.NEEDS_APPROVAL, Issue.CHANGED_APPROVAL) }
        }
        val nutritionIssueDays: Int get() = rows.count { row ->
            row.kinds.any { it in setOf(Issue.INCOMPLETE_NUTRITION, Issue.NO_POSITIVE_TOTAL) }
        }
    }

    fun build(
        window: EffectsActionSupport.Window?,
        diary: List<HabitDay>,
        confirmations: List<EnergyConfirmation>,
        meals: List<MealPlanEntity>,
        ingredients: List<RecipeIngredientEntity>,
        recipes: List<RecipeEntity> = emptyList(),
    ): Result? {
        if (window == null) return null // Active Diet Break or no completed days in the new stage.
        val dates = DiaryCoverageSupport.rows(window.from, window.through, diary, confirmations)
        // Completed meals only. A legacy weekday without an explicit completion date, or a
        // mismatch between dated plan and completion, isn't enough to assign an issue to a day.
        val completed = meals.asSequence().filter { it.id > 0 && it.isCompleted }
            .distinctBy { it.id }.mapNotNull { meal ->
                val day = meal.completedDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
                    ?: return@mapNotNull null
                if (day < window.from || day > window.through || LegacyPlanDates.knownDate(meal) != day)
                    return@mapNotNull null
                day to meal
            }.groupBy({ it.first }, { it.second })
        val plateRows = ingredients.filter { it.recipeId < 0 && it.foodName == PlateWeightSupport.RECORD }
            .groupBy { it.recipeId }
        val recipeById = recipes.associateBy { it.id }
        val structuredById = ingredients.filter { it.recipeId > 0 }.groupBy { it.recipeId }
        val paired = mutableListOf<Pair<Int, Int>>()
        val out = mutableListOf<DayIssue>()
        for (row in dates) {
            val kinds = linkedSetOf<Issue>()
            val details = linkedSetOf<String>()
            val day = row.day
            when (row.status) {
                DiaryCoverageStatus.NO_MEALS -> kinds.add(Issue.NO_MEALS)
                DiaryCoverageStatus.PENDING -> kinds.add(Issue.NEEDS_APPROVAL)
                DiaryCoverageStatus.CHANGED -> kinds.add(Issue.CHANGED_APPROVAL)
                DiaryCoverageStatus.APPROVED -> Unit
            }
            if (day != null) {
                if (!day.nutritionComplete) kinds.add(Issue.INCOMPLETE_NUTRITION)
                if (day.calories <= 0) kinds.add(Issue.NO_POSITIVE_TOTAL)
                if (day.targetCalories <= 0) kinds.add(Issue.NO_SAVED_TARGET)
            }
            for (meal in completed[row.date].orEmpty()) {
                val title = meal.recipeTitle.ifBlank { meal.mealType }
                val plate = plateRows[-meal.id].orEmpty()
                val entry = PlateWeightSupport.entry(meal, plate)
                if (!meal.servings.isFinite() || meal.servings <= 0f ||
                    plate.size > 1 || (plate.isNotEmpty() && (entry == null ||
                            plate.any { it.unit !in setOf("estimated", "measured") }))) {
                    kinds.add(Issue.INCONSISTENT_PORTION)
                    details.add("$title – sprawdź zgodność zapisanej porcji")
                }
                if (entry?.estimated == true || plate.any { it.unit == "estimated" }) {
                    kinds.add(Issue.ESTIMATED_PLATE)
                    details.add("$title – szacunek wagi porcji")
                }
                // Do not infer a historic missing ingredient from a later-edited recipe.
                // Only on a diary day already marked incomplete, give a hint based on
                // the CURRENT ingredient list, never a claim about what was actually eaten.
                if (day?.nutritionComplete == false) {
                    val recipe = recipeById[meal.recipeId] ?: continue
                    val structured = structuredById[recipe.id].orEmpty()
                    val items = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, ingredients)
                    val missing = items.filter { item ->
                        if (IngredientSubstitutionSupport.isIgnoredSeasoning(item.ingredientName)) return@filter false
                        val amount = item.quantityForMeal?.let {
                            IngredientSubstitutionSupport.quantityInGramsOrMl(item.ingredientName, it, item.unit, structured)
                        }
                        amount == null || !amount.isFinite() || amount <= 0f
                    }.map { it.ingredientName }.filter { it.isNotBlank() }.distinct()
                    if (missing.isNotEmpty()) {
                        kinds.add(Issue.UNRESOLVED_QUANTITY)
                        details.add("$title – w aktualnych składnikach sprawdź ilość: " + missing.take(3).joinToString(", ") +
                            if (missing.size > 3) " (+${missing.size - 3})" else "")
                    }
                }
            }
            // Also keep the existing window's confirmed estimate signal, even when an
            // older caller supplies no matching meal rows to this helper.
            if (row.date in window.estimatedPortions) kinds.add(Issue.ESTIMATED_PLATE)

            if (row.status == DiaryCoverageStatus.APPROVED && day != null &&
                day.nutritionComplete && day.calories > 0 && day.targetCalories > 0 &&
                Issue.ESTIMATED_PLATE !in kinds && Issue.INCONSISTENT_PORTION !in kinds && Issue.UNRESOLVED_QUANTITY !in kinds) {
                paired.add(day.calories to day.targetCalories)
            }
            if (kinds.isNotEmpty()) out.add(DayIssue(row.date, kinds, details.toList()))
        }
        val comparison = paired.takeIf { it.isNotEmpty() }?.let {
            Comparison(it.size, it.map { p -> p.first }.average(), it.map { p -> p.second }.average())
        }
        return Result(window.from, window.through, dates.size, out, comparison)
    }
}
