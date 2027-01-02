package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

data class RecipeMergeResult(val removed: Int, val retained: Int)

/** Conservative duplicate review: a name makes a group, but never authorizes deletion. */
internal object RecipeDuplicateSupport {
    private val scanSource = Regex("""https://world\.openfoodfacts\.org/product/([0-9]{6,18})""")
    private const val CODE = "Kod produktu OFF: "
    internal fun norm(value: String) = value.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    private fun body(value: String) = norm(value.substringBefore("\n\nZdjęcie: ").replace("\nUzupełniono brakujące wartości odżywcze przy ponownym imporcie (wartości szacunkowe).", ""))
    fun code(recipe: RecipeEntity): String? = scanSource.matchEntire(recipe.source.trim())?.groupValues?.get(1)
        ?: recipe.description.lineSequence().filter { it.startsWith(CODE) }.map { it.removePrefix(CODE).trim() }
            .singleOrNull()?.takeIf { it.matches(Regex("[0-9]{6,18}")) && recipe.source == QuickUseSupport.PRODUCT_SOURCE }
    fun codeMarker(product: SubstituteCandidate): String = product.barcode.takeIf {
        it.matches(Regex("[0-9]{6,18}")) && product.source in setOf(SubstituteOptionMode.OPEN_FOOD_FACTS, SubstituteOptionMode.BARCODE_SCAN, SubstituteOptionMode.LOCAL_DATABASE)
    }?.let { "\n$CODE$it" }.orEmpty()
    private fun macros(recipe: RecipeEntity) = listOf(recipe.calories, recipe.protein, recipe.carbs, recipe.fat)
    private fun cleanRows(rows: List<RecipeIngredientEntity>) = rows.map {
        it.copy(id = 0, recipeId = 0, foodName = norm(it.foodName), unit = norm(it.unit))
    }.groupingBy { it }.eachCount()
    data class ProductBasis(val amount: Float, val unit: String, val profile: List<Float>, val barcode: String?)
    fun productBasis(recipe: RecipeEntity, rows: List<RecipeIngredientEntity>): ProductBasis? {
        if (recipe.source != QuickUseSupport.PRODUCT_SOURCE && recipe.source != "Etykieta produktu" && scanSource.matchEntire(recipe.source.trim()) == null) return null
        val row = rows.singleOrNull() ?: return null
        val item = MealPlannerSupport.parseRecipeIngredients(recipe.ingredients, rows).singleOrNull() ?: return null
        val amount = row.grams
        val values = listOf(row.caloriesPer100g, row.proteinPer100g, row.carbsPer100g, row.fatPer100g)
        if (norm(row.foodName) != norm(recipe.title) || norm(item.name) != norm(recipe.title) ||
            row.unit !in listOf("g", "ml") || item.unit != row.unit || row.quantity != amount ||
            amount !in .01f..10000f || item.baseQuantity != amount || values.any { !it.isFinite() || it < 0f } ||
            !recipe.description.lineSequence().any { it.trim() == "Porcje: 1" } ||
            QuickUseSupport.cookedWeight(recipe) != null) return null
        // Edited macros are not a known proportional copy of the label anymore.
        if (macros(recipe) != values.map { (it * (amount / 100f)).roundToInt() }) return null
        return ProductBasis(amount, row.unit, values, code(recipe))
    }

    /** Compact browsing only: same-name variants stay independently selectable, never deleted. */
    fun libraryGroups(recipes: List<RecipeEntity>): List<List<RecipeEntity>> =
        recipes.filterNot { it.variantHidden }.groupBy { if (it.title.isBlank()) "id:${it.id}" else "title:${norm(it.title)}" }.values.toList()

    fun groups(recipes: List<RecipeEntity>): List<List<RecipeEntity>> =
        recipes.filter { !it.variantHidden && it.title.isNotBlank() }.groupBy { norm(it.title) }.values.filter { it.size > 1 }
            .map { list -> list.sortedWith(compareByDescending<RecipeEntity> { it.source == QuickUseSupport.PRODUCT_SOURCE }
                .thenByDescending { it.isFavorite }.thenByDescending { it.imageUrl.isNotBlank() }.thenBy { it.id }) }
            .sortedBy { norm(it.first().title) }

    /** Ratio means old serving count * ratio = new serving count. Null means keep separate. */
    fun ratio(duplicate: RecipeEntity, keeper: RecipeEntity, duplicateRows: List<RecipeIngredientEntity>,
        keeperRows: List<RecipeIngredientEntity>): Float? {
        if (norm(duplicate.title) != norm(keeper.title)) return null
        val a = productBasis(duplicate, duplicateRows)
        val b = productBasis(keeper, keeperRows)
        if (a != null && b != null && a.profile == b.profile && a.unit == b.unit &&
            (a.barcode == null || b.barcode == null || a.barcode == b.barcode) &&
            (a.barcode == b.barcode || (duplicate.imageUrl.isNotBlank() && duplicate.imageUrl == keeper.imageUrl))) {
            return (a.amount / b.amount).takeIf { it.isFinite() && it > 0f }
        }
        return 1f.takeIf {
            norm(duplicate.ingredients) == norm(keeper.ingredients) &&
            norm(duplicate.instructions) == norm(keeper.instructions) &&
            macros(duplicate) == macros(keeper) &&
            duplicate.source.trim() == keeper.source.trim() &&
            duplicate.category == keeper.category &&
            body(duplicate.description) == body(keeper.description) &&
            cleanRows(duplicateRows) == cleanRows(keeperRows)
        }
    }

    fun isSameImportedRecipe(incoming: RecipeEntity, old: RecipeEntity,
        incomingRows: List<RecipeIngredientEntity>, oldRows: List<RecipeIngredientEntity>): Boolean {
        if (incoming.source == QuickUseSupport.PRODUCT_SOURCE && old.source != QuickUseSupport.PRODUCT_SOURCE) return false
        if (ratio(incoming, old, incomingRows, oldRows) == 1f) return true
        // Retain the previous explicit nutrition-completion path, but never merge different
        // portion bases, known contradictory estimates, or different product codes.
        if (norm(incoming.title) != norm(old.title) || norm(incoming.ingredients) != norm(old.ingredients) ||
            norm(incoming.instructions) != norm(old.instructions) ||
            incoming.source.trim() != old.source.trim() || incoming.category != old.category ||
            body(incoming.description) != body(old.description) || cleanRows(incomingRows) != cleanRows(oldRows)) return false
        return macros(old).zip(macros(incoming)).all { (a, b) -> a == b || a <= 0 || b <= 0 }
    }

    /** Salvage verified OFF identity when the chosen legacy 100g card lacked it. */
    fun keeperWithProvenance(keeper: RecipeEntity, duplicate: RecipeEntity): RecipeEntity? {
        val sourceCode = code(duplicate) ?: return keeper
        if (code(keeper) == sourceCode) return keeper
        if (code(keeper) != null || keeper.source != QuickUseSupport.PRODUCT_SOURCE ||
            keeper.title.trim() != duplicate.title.trim()) return null
        val fiber = duplicate.description.lineSequence().filter {
            it.startsWith("Błonnik z Open Food Facts (g/100 g): ") || it.startsWith("Błonnik OFF — produkt: ")
        }.toList()
        val photo = keeper.description.substringAfter("\n\nZdjęcie: ", "")
        return keeper.copy(description = keeper.description.substringBefore("\n\nZdjęcie: ") +
            "\n$CODE$sourceCode" + fiber.joinToString("\n", prefix = if (fiber.isEmpty()) "" else "\n") +
            (if (photo.isBlank()) "" else "\n\nZdjęcie: $photo"))
    }

    fun convertedMeal(meal: MealPlanEntity, duplicate: RecipeEntity, keeper: RecipeEntity,
        ratio: Float, duplicateRows: List<RecipeIngredientEntity>, keeperRows: List<RecipeIngredientEntity>,
        overrides: List<RecipeIngredientEntity>): MealPlanEntity? {
        if (ratio != 1f && overrides.isNotEmpty()) return null
        val servings = meal.servings * ratio
        if (!servings.isFinite() || servings <= 0f || servings > 10000f) return null
        val converted = meal.copy(recipeId = keeper.id, servings = servings)
        val aRows = duplicateRows + overrides
        val bRows = keeperRows + overrides
        fun nutrition(n: ScaledMealNutrition) = listOf(n.calories, n.protein, n.carbs, n.fat, n.isPartial)
        if (nutrition(IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(meal, duplicate, aRows)) !=
            nutrition(IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(converted, keeper, bRows))) return null
        val before = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(duplicate, meal, aRows)
        val after = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(keeper, converted, bRows)
        if (before.size != after.size || before.zip(after).any { (a, b) ->
            norm(a.ingredientName) != norm(b.ingredientName) || a.unit != b.unit ||
                !(a.quantityForMeal == b.quantityForMeal || (a.quantityForMeal != null && b.quantityForMeal != null &&
                    abs(a.quantityForMeal - b.quantityForMeal) < .001f))
        }) return null
        val oldFiber = MealFiberSupport.evidence(meal, duplicate, aRows)
        val newFiber = MealFiberSupport.evidence(converted, keeper, bRows)
        // Missing fibre can become known from the same verified product, but known evidence must not disappear/change.
        if (oldFiber.labelGrams != null && (newFiber.labelGrams == null ||
                abs(oldFiber.labelGrams - newFiber.labelGrams) > .001)) return null
        if (oldFiber.referenceGrams != null && (newFiber.referenceGrams == null ||
                abs(oldFiber.referenceGrams - newFiber.referenceGrams) > .001)) return null
        return converted
    }
}
