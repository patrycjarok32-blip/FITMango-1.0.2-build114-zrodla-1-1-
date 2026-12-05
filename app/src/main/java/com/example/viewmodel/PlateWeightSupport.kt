package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import kotlin.math.abs
import kotlin.math.max

internal object PlateWeightSupport {
    const val RECORD = "__FITMANGO_PLATE_WEIGHT_V1__"
    data class Reference(val gramsPerPortion: Float, val estimated: Boolean)
    data class Entry(val grams: Float, val estimated: Boolean)

    private val lightSeasoning = Regex(
        """^[\d\s–—-]*(?:(?:liść|liście|liści|listki|listków)\s+(?:bazylii|mięty|oregano)|(?:szczypta|szczypty|szczypt)\s+(?:soli|pieprzu))\b""",
        RegexOption.IGNORE_CASE,
    )

    fun reference(
        meal: MealPlanEntity,
        recipe: RecipeEntity?,
        items: List<ResolvedMealIngredientItem>,
        rows: List<RecipeIngredientEntity>,
        batchWeight: Float?,
    ): Reference? {
        batchWeight?.let { return Reference(it, false) }
        if (recipe == null) return null
        // A measured recipe weight is for its original ingredient list, not a modified meal.
        if (items.none { it.substitution != null } &&
            IngredientSubstitutionSupport.getSubstitutionsForMeal(meal.id, rows).isEmpty()
        ) QuickUseSupport.cookedWeight(recipe)?.let { (total, portions) ->
            return Reference(QuickUseSupport.portionWeight(total, portions), false)
        }
        if (RecipePortionSupport.cookidooYield(recipe) == null || items.isEmpty()) return null
        val structured = rows.filter { it.recipeId == recipe.id }
        var total = 0f
        for (item in items) {
            val weight = item.quantityForMeal?.let { quantity ->
                // The quantity converter also accepts ml: use the approximation 1 ml ≈ 1 g.
                // The resulting reference is explicitly labelled as an estimate.
                IngredientSubstitutionSupport.quantityInGramsOrMl(item.ingredientName, quantity, item.unit, structured)
                    ?.takeIf { it.isFinite() && it > 0f }
            }
            if (weight != null) total += weight
            else if (!IngredientSubstitutionSupport.isIgnoredSeasoning(item.ingredientName) &&
                !lightSeasoning.containsMatchIn(item.ingredientName.trim())
            ) return null // Never treat an unknown main ingredient as weightless.
        }
        return (total / MealPlannerSupport.safeServings(meal.servings))
            .takeIf { it.isFinite() && it in 1f..100000f }?.let { Reference(it, true) }
    }

    fun row(mealId: Long, rowId: Long, eaten: Float, reference: Reference): RecipeIngredientEntity =
        RecipeIngredientEntity(id = rowId, recipeId = -mealId, foodName = RECORD,
            quantity = reference.gramsPerPortion, grams = eaten,
            unit = if (reference.estimated) "estimated" else "measured",
            caloriesPer100g = -1f, proteinPer100g = -1f, carbsPer100g = -1f, fatPer100g = -1f)

    fun entry(meal: MealPlanEntity, rows: List<RecipeIngredientEntity>): Entry? {
        if (!meal.isCompleted) return null
        val row = rows.firstOrNull { it.recipeId == -meal.id && it.foodName == RECORD } ?: return null
        val servings = runCatching { MealPlannerSupport.servingsFromGrams(row.grams, row.quantity) }.getOrNull() ?: return null
        if (abs(servings - meal.servings) > max(0.00001f, servings * 0.00001f)) return null
        return Entry(row.grams, row.unit == "estimated")
    }
}
