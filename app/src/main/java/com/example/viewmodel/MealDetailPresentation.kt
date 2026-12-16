package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity

/** Read-only result prepared away from composition. Inputs and nutrition semantics stay unchanged. */
internal data class MealDetailPresentation(
    val scopedRows: List<RecipeIngredientEntity>,
    val recipeRows: List<RecipeIngredientEntity>,
    val nutrition: ScaledMealNutrition,
    val ingredients: List<ResolvedMealIngredientItem>,
    val missing: List<ResolvedMealIngredientItem>,
    val missingMacros: Set<ResolvedMealIngredientItem>,
    val quantityInBaseUnit: Map<ResolvedMealIngredientItem, Float?>,
    val energyLabels: Map<ResolvedMealIngredientItem, String>,
    val batchWeight: Float?,
    val glycemic: MealGlycemicContext.Result = MealGlycemicContext.estimate(ingredients,
        nutrition.carbs.takeUnless { nutrition.isPartial }),
) {
    companion object {
        fun build(meal: MealPlanEntity, recipe: RecipeEntity?, allRows: List<RecipeIngredientEntity>, includeLabels: Boolean = true): MealDetailPresentation {
            val scoped = allRows.filter {
                it.recipeId == recipe?.id || (meal.id > 0L && it.recipeId == -meal.id)
            }
            val structured = scoped.filter { it.recipeId == recipe?.id }
            val resolved = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, scoped)
            val nutrition = IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, recipe, scoped)
            val quantity = resolved.associateWith { item ->
                item.quantityForMeal?.let {
                    IngredientSubstitutionSupport.quantityInGramsOrMl(item.ingredientName, it, item.unit, structured)
                }
            }
            val missingMacros = resolved.filterTo(mutableSetOf()) { MealConvenienceSupport.hasMissingNutrition(it, structured) }
            val missing = resolved.filter { item ->
                !IngredientSubstitutionSupport.isIgnoredSeasoning(item.ingredientName) &&
                    (quantity[item]?.let { it.isFinite() && it > 0 } != true || item in missingMacros)
            }
            val labels = if (!includeLabels) emptyMap() else resolved.associateWith {
                IngredientSubstitutionSupport.ingredientEnergyLabel(it.ingredientName, it.quantityForMeal, it.unit, structured, it.substitution)
            }
            return MealDetailPresentation(scoped, structured, nutrition, resolved, missing, missingMacros, quantity,
                labels, MealConvenienceSupport.batchPortionWeight(meal.id, scoped),
                MealGlycemicContext.estimateForMeal(resolved, nutrition.carbs.takeUnless { nutrition.isPartial },
                    recipe, meal, structured))
        }
    }
}
