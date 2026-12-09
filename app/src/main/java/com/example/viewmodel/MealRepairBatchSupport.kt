package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class MealRepairBatchEntry(
    val meal: MealPlanEntity,
    val recipe: RecipeEntity?,
    val rows: List<RecipeIngredientEntity>,
    val picks: List<MealRepairPick>,
)
internal data class MealRepairBatch(
    val entries: List<MealRepairBatchEntry>,
    val reviewCount: Int,
)
internal object MealRepairBatchSupport {
    suspend fun preview(recipes: List<RecipeEntity>, meals: List<MealPlanEntity>, rows: List<RecipeIngredientEntity>): MealRepairBatch {
        val scope = currentCoroutineContext()
        val byRecipeId = recipes.associateBy { it.id }
        val byTitle = recipes.groupBy { it.title.lowercase() }
        val byOwner = rows.groupBy { it.recipeId }
        val catalog = MealRepairSupport.index(rows)
        var requireReview = 0
        val entries = meals.mapNotNull { meal ->
            scope.ensureActive()
            if (meal.id <= 0L) return@mapNotNull null
            val recipe = byRecipeId[meal.recipeId] ?: byTitle[meal.recipeTitle.lowercase()]?.minByOrNull { it.id }
            val scoped = byOwner[-meal.id].orEmpty() + recipe?.let { byOwner[it.id] }.orEmpty()
            val detail = MealDetailPresentation.build(meal, recipe, scoped, includeLabels = false)
            if (detail.missing.isEmpty()) return@mapNotNull null
            val picks = MealRepairSupport.build(detail, catalog).mapNotNull { row -> row.proposed("", true) }
            requireReview += detail.missing.size - picks.size
            if (picks.isEmpty()) null else MealRepairBatchEntry(meal, recipe, detail.scopedRows, picks)
        }
        return MealRepairBatch(entries.sortedWith(compareByDescending<MealRepairBatchEntry> { it.meal.dayOfWeek }
            .thenBy { it.meal.id }), requireReview)
    }
}
