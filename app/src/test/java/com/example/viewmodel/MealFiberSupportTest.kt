package com.example.viewmodel

import com.example.api.OpenFoodFactsClient
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import org.junit.Assert.*
import org.junit.Test

class MealFiberSupportTest {
    private fun meal(recipe: RecipeEntity, servings: Float = 1f) = MealPlanEntity(id = 20,
        dayOfWeek = "2026-12-28", mealType = "Obiad", recipeId = recipe.id,
        recipeTitle = recipe.title, calories = recipe.calories, servings = servings)
    private fun recipe(ingredients: String, description: String = "", source: String = "App") =
        RecipeEntity(id = 42, title = "Przepis", description = description, ingredients = ingredients,
            instructions = "", calories = 300, protein = 20, carbs = 30, fat = 10,
            category = "Obiad", source = source)

    @Test fun referenceUsesCookidooBatchAndActualPortionWithoutGuessingUnsupportedIngredients() {
        val r = recipe("Płatki owsiane — 200 g\nMaliny — 80 g\nBanan — 100 g\nMleko — 100 ml\nSoczewica — 100 g",
            description = "Porcje: 4", source = "Cookidoo")
        val e = MealFiberSupport.evidence(meal(r, servings = 2f), r, emptyList())
        assertEquals(7.8 + 1.32 + .75, e.referenceGrams!!, .001)
        assertEquals(3, e.knownItems)
        assertEquals(5, e.items)
        assertNull(e.labelGrams)
    }

    @Test fun ambiguousPreparationWeightOrBatchRemainUnknownButExplicitCannedLentilsAreRecognised() {
        val r = recipe("Gotowane płatki owsiane — 100 g\nSuszone maliny — 50 g\nJabłko — 1 szt\nBanan — 100 ml\nSoczewica z puszki — 80 g")
        val e = MealFiberSupport.evidence(meal(r), r, emptyList())
        assertEquals(6.3, e.referenceGrams!!, .001)
        assertEquals(1, e.knownItems)
        assertEquals(5, e.items)
        val uncertain = r.copy(source = "PDF", description = "Porcje: 4")
        assertNull(MealFiberSupport.evidence(meal(uncertain), uncertain, emptyList()).referenceGrams)
        val unknownYield = r.copy(source = "Cookidoo", description = "")
        assertNull(MealFiberSupport.evidence(meal(unknownYield), unknownYield, emptyList()).referenceGrams)
    }

    @Test fun explicitlySourcedOffFiberIsPersistedForGramBasedScanAndNotCountedTwice() {
        val response = OpenFoodFactsClient.parseProductResponseJson(
            """{"status":1,"product":{"product_name":"Jabłko","code":"1234567890123","nutriments":{"energy-kcal_100g":50,"proteins_100g":1,"carbohydrates_100g":10,"fat_100g":0,"fiber_100g":"4,2"}}}"""
        )
        val product = IngredientSubstitutionSupport.fromOpenFoodFactsProduct(response.product!!,
            SubstituteOptionMode.BARCODE_SCAN)!!
        assertEquals(4.2f, product.fiberPer100g!!, .001f)
        val r = ScannedProductMealSupport.recipe(product, 100f, "g").copy(id = 42)
        val e = MealFiberSupport.evidence(meal(r, servings = 1.5f), r, emptyList())
        assertEquals(6.3, e.labelGrams!!, .001)
        assertNull(e.referenceGrams)
        assertEquals(1, e.knownItems)
        val unknown = ScannedProductMealSupport.recipe(product.copy(fiberPer100g = null), 100f, "g").copy(id = 42)
        val u = MealFiberSupport.evidence(meal(unknown), unknown, emptyList())
        assertNull(u.labelGrams)
        assertNull(u.referenceGrams)
        val liquid = ScannedProductMealSupport.recipe(product, 100f, "ml").copy(id = 42)
        assertEquals(0, MealFiberSupport.evidence(meal(liquid), liquid, emptyList()).knownItems)
        val edited = r.copy(ingredients = r.ingredients + "\nBanan — 100 g")
        assertEquals(0, MealFiberSupport.evidence(meal(edited), edited, emptyList()).knownItems)
        val renamed = r.copy(title = "Banan", ingredients = "Banan — 100 g")
        assertEquals(0, MealFiberSupport.evidence(meal(renamed), renamed, emptyList()).knownItems)
        val differentBarcode = r.copy(source = "https://world.openfoodfacts.org/product/1234567890124")
        assertEquals(0, MealFiberSupport.evidence(meal(differentBarcode), differentBarcode, emptyList()).knownItems)
        val multiline = ScannedProductMealSupport.recipe(product.copy(name = "Jabłko\nBanan"), 100f, "g").copy(id = 42)
        assertFalse(multiline.description.contains("Błonnik z Open Food Facts"))

    }

    @Test fun zeroFromExplicitProductValueIsDataButUnavailableValuesNeverBecomeZero() {
        val p = SubstituteCandidate("Produkt", barcode = "1234567890123", caloriesPer100g = 50f,
            proteinPer100g = 1f, carbsPer100g = 10f, fatPer100g = 0f, fiberPer100g = 0f,
            source = SubstituteOptionMode.BARCODE_SCAN)
        val r = ScannedProductMealSupport.recipe(p, 100f, "g").copy(id = 42)
        val zero = MealFiberSupport.evidence(meal(r), r, emptyList())
        val unknownRecipe = recipe("Nieznany składnik — 100 g")
        val unknown = MealFiberSupport.evidence(meal(unknownRecipe), unknownRecipe, emptyList())
        val combined = MealFiberSupport.summarize(listOf(zero, unknown))
        assertEquals(0.0, combined.labelGrams!!, .001)
        assertNull(combined.referenceGrams)
        assertEquals(1, combined.knownItems)
        assertEquals(2, combined.items)
        assertTrue(combined.hasData)
    }
}
