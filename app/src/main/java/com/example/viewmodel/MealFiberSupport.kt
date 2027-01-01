package com.example.viewmodel

import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import java.text.Normalizer
import java.util.Locale

/** Partial fibre evidence. No missing value is ever imputed as zero. */
internal object MealFiberSupport {
    private const val OFF_MARKER = "Błonnik z Open Food Facts (g/100 g): "
    private const val OFF_IDENTITY = "Błonnik OFF — produkt: "
    private val scanOrigin = Regex("""https://world\.openfoodfacts\.org/product/[0-9]{6,18}""")
    private val barcode = Regex("""[0-9]{6,18}""")

    data class Evidence(
        val labelGrams: Double? = null, val referenceGrams: Double? = null,
        val knownItems: Int = 0, val items: Int = 1
    )
    data class Summary(
        val labelGrams: Double?, val referenceGrams: Double?, val knownItems: Int,
        val items: Int, val componentsWithData: Int, val components: Int
    ) {
        val hasData get() = knownItems > 0
    }

    fun summarize(rows: List<Evidence>): Summary = Summary(
        rows.mapNotNull { it.labelGrams }.takeIf { it.isNotEmpty() }?.sum(),
        rows.mapNotNull { it.referenceGrams }.takeIf { it.isNotEmpty() }?.sum(),
        rows.sumOf { it.knownItems }, rows.sumOf { it.items },
        rows.count { it.knownItems > 0 }, rows.size
    )

    // Keep explicitly sourced numeric data in the existing human-readable recipe
    // metadata, like portion yield. No Room/backup schema changes. The marker is
    // only trusted for an unedited, single-ingredient, gram-based OFF scan.
    private fun singleLineName(name: String): Boolean = name.isNotBlank() && name.none {
        it.isISOControl() || it == '\u0085' || it == '\u2028' || it == '\u2029'
    }

    fun scannedMarker(product: SubstituteCandidate, unit: String): String {
        val value = product.fiberPer100g?.takeIf { it.isFinite() && it in 0f..100f } ?: return ""
        if (unit != "g" || !barcode.matches(product.barcode) || !singleLineName(product.name) ||
            product.source !in setOf(SubstituteOptionMode.OPEN_FOOD_FACTS, SubstituteOptionMode.BARCODE_SCAN)) return ""
        return "\n$OFF_MARKER$value\n$OFF_IDENTITY${product.barcode} | ${product.name.trim()}"
    }

    private fun key(raw: String) = Normalizer.normalize(raw.trim().lowercase(Locale.ROOT), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").replace('ł', 'l').replace(Regex("\\s+"), " ")

    // Typical food-composition values from two NHS public patient information tables.
    // Exact names only: no substring matches, no cooked oats, no dried raspberries,
    // no generic lentils where cooked/dry/canned state is unknown.
    // https://www.plymouthhospitals.nhs.uk/display-pil/pil-constipation-in-adults-4069/
    // https://www.worcsacute.nhs.uk/leaflets/high-fibre-diet/
    private fun reference(name: String): Double? = when (key(name)) {
        "platki owsiane", "platki owsiane gorskie", "platkow owsianych", "oats", "uncooked oats", "rolled oats" -> 7.8
        "maliny", "malin", "raspberries" -> 3.3
        "jablko", "jablka", "jablek", "apple", "apples" -> 2.4
        "banan", "banany", "bananow", "banana", "bananas" -> 1.5
        "soczewica z puszki", "soczewica konserwowa", "soczewicy z puszki", "canned lentils" -> 6.3 / 80.0 * 100.0
        else -> null
    }

    private fun grams(amount: Float?, unit: String): Double? {
        val quantity = amount?.takeIf { it.isFinite() && it > 0f }?.toDouble() ?: return null
        val result = when (key(unit)) {
            "g", "gr", "gram", "gramy", "gramow" -> quantity
            "kg" -> quantity * 1000
            else -> return null
        }
        return result.takeIf { it in 0.0..100_000.0 }
    }

    fun evidence(meal: MealPlanEntity, recipe: RecipeEntity?, ingredients: List<RecipeIngredientEntity>): Evidence {
        if (recipe == null || !meal.servings.isFinite() || meal.servings <= 0f) return Evidence()
        val structured = ingredients.filter { it.recipeId == recipe.id }
        val parsed = MealPlannerSupport.parseRecipeIngredients(recipe.ingredients, structured)
        val substitutions = IngredientSubstitutionSupport.getSubstitutionsForMeal(meal.id, ingredients)
        val resolved = IngredientSubstitutionSupport.resolveMealIngredientsWithSubstitutions(recipe, meal, ingredients)
        val verifiedCode = RecipeDuplicateSupport.code(recipe)
        if (verifiedCode != null && (scanOrigin.matches(recipe.source) || recipe.source == QuickUseSupport.PRODUCT_SOURCE)) {
            val value = recipe.description.lineSequence().filter { it.startsWith(OFF_MARKER) }.toList()
                .singleOrNull()?.removePrefix(OFF_MARKER)?.toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..100.0 }
                ?: return Evidence()
            val identity = recipe.description.lineSequence().filter { it.startsWith(OFF_IDENTITY) }
                .toList().singleOrNull() ?: return Evidence()
            if (!singleLineName(recipe.title) || identity != "$OFF_IDENTITY${verifiedCode} | ${recipe.title.trim()}")
                return Evidence()
            val raw = parsed.singleOrNull() ?: return Evidence()
            val item = resolved.singleOrNull() ?: return Evidence()
            if (substitutions.isNotEmpty() || raw.name.trim() != recipe.title.trim() || key(raw.unit) != "g" ||
                !recipe.description.lineSequence().any { it.trim() == "Porcje: 1" }) return Evidence()
            val weight = grams(item.quantityForMeal, item.unit) ?: return Evidence()
            return Evidence(labelGrams = value * weight / 100, knownItems = 1)
        }
        // A branded product without an explicit fibre value is unknown even when
        // its product name happens to be one of the generic reference foods.
        if (recipe.source.contains("openfoodfacts", ignoreCase = true) ||
            recipe.source == QuickUseSupport.PRODUCT_SOURCE || recipe.source == "Etykieta produktu") return Evidence()
        val cookidoo = RecipePortionSupport.isCookidoo(recipe.source)
        if (cookidoo && RecipePortionSupport.cookidooYield(recipe) == null) return Evidence(items = resolved.size.coerceAtLeast(1))
        // Other import formats may contain a whole batch with an unresolved
        // portion basis. Do not multiply that ingredient list as one portion.
        val yieldLine = recipe.description.lineSequence().firstOrNull { it.trim().startsWith("Porcje:", true) }
        if (!cookidoo && yieldLine != null &&
            yieldLine.substringAfter(':').trim().replace(',', '.').toFloatOrNull() != 1f)
            return Evidence(items = resolved.size.coerceAtLeast(1))
        if (!cookidoo && yieldLine == null && recipe.source != "App") return Evidence(items = resolved.size.coerceAtLeast(1))
        val values = resolved.mapNotNull { row ->
            // Substitutions may identify a branded product and lack stored fibre.
            if (row.substitution != null) return@mapNotNull null
            val base = parsed.singleOrNull { it.name == row.originalIngredientName } ?: return@mapNotNull null
            // The resolver defaults an absent unit to grams; require evidence in the
            // original row instead of accepting that fallback or estimating piece weights.
            if (grams(base.baseQuantity, base.unit) == null) return@mapNotNull null
            val weight = grams(row.quantityForMeal, row.unit) ?: return@mapNotNull null
            val typical = reference(row.ingredientName) ?: return@mapNotNull null
            typical * weight / 100
        }
        return Evidence(referenceGrams = values.takeIf { it.isNotEmpty() }?.sum(),
            knownItems = values.size, items = resolved.size.coerceAtLeast(1))
    }
}
