package com.example.viewmodel

import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity

data class CookingIngredient(
    val id: String, val name: String, val display: String, val originalName: String = name,
    val quantity: Float? = null, val unit: String = "", val substituted: Boolean = false,
    val replacementCaloriesPer100: Float? = null,
) {
    /** Use the amount currently being cooked, not the recipe's unscaled quantity. */
    fun lineForReplacement(): String {
        val conversion = when (unit.lowercase(java.util.Locale.ROOT)) {
            "g" -> 1f to "g"; "kg" -> 1000f to "g"
            "ml" -> 1f to "ml"; "l" -> 1000f to "ml"
            else -> null
        }
        val amount = quantity?.takeIf { it.isFinite() && it > 0f }
        return if (conversion != null && amount != null)
            "$name — ${MealPlannerSupport.formatQuantityNumber(amount * conversion.first)} ${conversion.second}"
        else name
    }

    fun replaceForCooking(product: SubstituteCandidate, amount: Float, newUnit: String): CookingIngredient =
        copy(name = product.name, quantity = amount, unit = newUnit, substituted = true,
            replacementCaloriesPer100 = product.caloriesPer100g.takeIf {
                IngredientSubstitutionSupport.normalizeMassOrVolumeUnit(product.defaultUnit) == newUnit
            },
            display = "${product.name} — ${MealPlannerSupport.formatQuantityNumber(amount)} $newUnit")
}

object CookingIngredientsSupport {
    fun fromRecipe(recipe: RecipeEntity, rows: List<RecipeIngredientEntity> = emptyList()): List<CookingIngredient> =
        MealPlannerSupport.parseRecipeIngredients(recipe.ingredients, rows.filter { it.recipeId == recipe.id })
            .mapIndexed { index, item -> CookingIngredient(index.toString(), item.name,
                item.formatForServings(1f).let { if (item.baseQuantity == null) "$it • ilość według przepisu" else it }, quantity = item.baseQuantity, unit = item.unit) }

    fun fromMeal(items: List<ResolvedMealIngredientItem>): List<CookingIngredient> = items.mapIndexed { index, item ->
        CookingIngredient(index.toString(), item.ingredientName,
            item.displayLine.removePrefix("- ").let { if (item.quantityForMeal == null) "$it • ilość według przepisu" else it },
            item.originalIngredientName, item.quantityForMeal, item.unit,
            substituted = item.substitution != null,
            replacementCaloriesPer100 = item.substitution?.caloriesPer100g)
    }

    // A conservative textual association; no invented per-step quantities or allocation.
    private val ignored = setOf("naturalny", "naturalna", "swiezy", "swieza", "mrozony", "mrozona", "nasiona", "nasion", "nasionami", "szt", "gram", "lyzka", "lyzki", "opcjonalnie", "lub", "bialy", "biala", "pelnoziarnista")
    private fun words(text: String) = ProduceSupport.normalize(text).split(Regex("[^a-z]+"))
        .filter { it.length >= 3 && it !in ignored }
    fun forStep(step: String, items: List<CookingIngredient>): List<CookingIngredient> {
        val text = words(step)
        return items.filter { item ->
            words(item.name + " " + item.originalName).any { token ->
                val stem = token.take(if (token.length <= 4 || token.startsWith("jaj")) 3 else 4)
                text.any { it.startsWith(stem) }
            } || (ProduceSupport.normalize(step).contains("przypraw") &&
                listOf("sol", "pieprz", "przypraw", "kurkum", "cynamon", "oregano", "bazyl").any { ProduceSupport.normalize(item.name).startsWith(it) })
        }
    }
    fun scaled(items: List<CookingIngredient>, factor: Float): List<CookingIngredient> {
        require(factor.isFinite() && factor > 0)
        return items.map { item -> item.quantity?.let { q -> item.copy(quantity = q * factor,
            display = "${item.name} — ${MealPlannerSupport.formatQuantityNumber(q * factor)} ${item.unit}".trim()) } ?: item }
    }
    /** Full calorie total only when every ingredient has a known quantity and energy profile.
     * Unknown ingredients must never silently count as zero calories. */
    fun verifiedCalories(items: List<CookingIngredient>): Int? {
        if (items.isEmpty()) return null
        var sum = 0.0
        for (item in items) {
            val quantity = item.quantity?.takeIf { it.isFinite() && it > 0f } ?: return null
            val factor = when (item.unit.trim().lowercase(java.util.Locale.ROOT)) {
                "g", "ml" -> 1.0
                "kg", "l" -> 1000.0
                else -> return null
            }
            val kcal = if (item.substituted) item.replacementCaloriesPer100
                else IngredientSubstitutionSupport.lookupKnownIngredientNutrition(item.originalName)?.caloriesPer100g
            if (kcal == null || !kcal.isFinite() || kcal < 0f) return null
            sum += quantity * factor * kcal / 100.0
        }
        return sum.takeIf { it.isFinite() && it <= Int.MAX_VALUE }?.let { kotlin.math.round(it).toInt() }
    }

    fun displayForStep(step: String, item: CookingIngredient): String {
        val quantity = item.quantity ?: return item.display
        val normalized = ProduceSupport.normalize(step)
        val stems = words(item.name + " " + item.originalName).map { it.take(if (it.length <= 4 || it.startsWith("jaj")) 3 else 4) }.distinct()
        val half = stems.any { stem -> Regex("(?:1/2|½|polowe|polowa)\\s+" + Regex.escape(stem) + "[a-z]*\\b").containsMatchIn(normalized) }
        return if (half) "${item.name} — ${MealPlannerSupport.formatQuantityNumber(quantity / 2f)} ${item.unit} (½ ilości)".trim() else item.display
    }

}
