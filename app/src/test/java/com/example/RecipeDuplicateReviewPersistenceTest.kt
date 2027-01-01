package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.*
import com.example.viewmodel.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecipeDuplicateReviewPersistenceTest {
    private val product = SubstituteCandidate("Monkey nuts", barcode = "1234567890128",
        imageUrl = "https://example.test/label.jpg", caloriesPer100g = 563f, proteinPer100g = 6f,
        carbsPer100g = 20f, fatPer100g = 45f, fiberPer100g = 8f, source = SubstituteOptionMode.BARCODE_SCAN)
    private fun database() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()

    @Test fun repeatedProductScansSaveOneLibraryCardAndDifferentAmountsInDiary(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val basis = QuickUseSupport.productRecipe(product)
            val ingredient = ScannedProductMealSupport.ingredient(product, 100f, "g")
            val id1 = dao.addCanonicalProductMeal(basis, ingredient, 20f, 113, "2026-12-30", "Przekąska")
            val id2 = dao.addCanonicalProductMeal(basis, ingredient, 50f, 282, "2026-12-31", "Przekąska")
            val recipe = dao.getAllRecipes().first().single()
            val first = dao.mealById(id1)!!
            val second = dao.mealById(id2)!!
            assertEquals(first.recipeId, second.recipeId)
            assertEquals(.2f, first.servings, .0001f)
            assertEquals(.5f, second.servings, .0001f)
            assertEquals(113, first.calories)
            assertEquals(282, second.calories)
            val rows = dao.ingredientsByRecipeId(recipe.id)
            assertEquals(113, IngredientSubstitutionSupport.calculateMealNutritionWithSubstitutions(first, recipe, rows).calories)
            assertEquals(1.6, MealFiberSupport.evidence(first, recipe, rows).labelGrams!!, .0001)
        } finally { db.close() }
    }

    @Test fun confirmedProductMergeScalesPortionAndKeepsConsumedTimestampAndFavourite(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val keeperId = dao.saveImportedRecipe(QuickUseSupport.productRecipe(product),
                listOf(ScannedProductMealSupport.ingredient(product, 100f, "g")))
            val variant = ScannedProductMealSupport.recipe(product, 20f, "g").copy(isFavorite = true)
            val variantId = dao.saveImportedRecipe(variant, listOf(ScannedProductMealSupport.ingredient(product, 20f, "g")))
            val original = MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Przekąska", recipeId = variantId,
                recipeTitle = variant.title, calories = 113, isCompleted = true, completedDate = "2026-12-30", completedAtMillis = 123456L)
            val mealId = dao.insertMealPlan(original)
            val merged = dao.mergeReviewedRecipes(keeperId, listOf(variantId), emptySet())
            assertEquals(RecipeMergeResult(1, 0), merged)
            assertNull(dao.recipeById(variantId))
            val kept = dao.recipeById(keeperId)!!
            assertTrue(kept.isFavorite)
            assertEquals(product.imageUrl, kept.imageUrl)
            assertEquals(original.copy(id = mealId, recipeId = keeperId, servings = .2f), dao.mealById(mealId))
            assertEquals(1, dao.getAllRecipes().first().size)
        } finally { db.close() }
    }

    @Test fun identicalDishPhotoVariantsMergeButSameTitleDifferentRecipeAndProtectedReferenceDoNot(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val original = RecipeEntity(title = "Enchimento de fajitas", description = "Porcje: 1",
                ingredients = "Kurczak — 80 g", instructions = "Usmaż.", calories = 131,
                protein = 13, carbs = 10, fat = 4, category = "Przekąska", source = "Cookidoo", imageUrl = "https://example.test/one")
            val a = dao.insertRecipe(original)
            val b = dao.insertRecipe(original.copy(imageUrl = "https://example.test/two", isFavorite = true,
                description = "Porcje: 1\n\nZdjęcie: inne"))
            val c = dao.insertRecipe(original.copy(ingredients = "Tofu — 120 g"))
            val protected = dao.insertRecipe(original.copy(imageUrl = "https://example.test/three"))
            val mealId = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Obiad",
                recipeId = b, recipeTitle = original.title, calories = 131, isCompleted = true, completedDate = "2026-12-30"))
            assertEquals(RecipeMergeResult(1, 2), dao.mergeReviewedRecipes(a, listOf(b, c, protected), setOf(protected)))
            assertEquals(a, dao.mealById(mealId)!!.recipeId)
            assertTrue(dao.mealById(mealId)!!.isCompleted)
            assertTrue(dao.recipeById(a)!!.isFavorite)
            assertEquals(original.imageUrl, dao.recipeById(a)!!.imageUrl)
            assertNotNull(dao.recipeById(c))
            assertNotNull(dao.recipeById(protected))
        } finally { db.close() }
    }

    @Test fun olderHundredGramCardAndHalfPortionCanMergeWithoutLosingProductCode(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val bar = product.copy(name = "Blueberry & Almond Butter Wildfarmed", caloriesPer100g = 456f,
                proteinPer100g = 6f, carbsPer100g = 50f, fatPer100g = 24f, fiberPer100g = null)
            val basis = QuickUseSupport.productRecipe(bar).let {
                it.copy(description = it.description.substringBefore("\nKod produktu OFF:"))
            }
            val keeper = dao.insertRecipe(basis)
            dao.insertIngredient(ScannedProductMealSupport.ingredient(bar, 100f, "g").copy(recipeId = keeper))
            val variant = dao.saveImportedRecipe(ScannedProductMealSupport.recipe(bar, 50f, "g"),
                listOf(ScannedProductMealSupport.ingredient(bar, 50f, "g")))
            val meal = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Przekąska",
                recipeId = variant, recipeTitle = bar.name, calories = 228))
            assertEquals(RecipeMergeResult(1, 0), dao.mergeReviewedRecipes(keeper, listOf(variant), emptySet()))
            assertEquals(.5f, dao.mealById(meal)!!.servings, .0001f)
            assertEquals(228, dao.mealById(meal)!!.calories)
            assertEquals(bar.barcode, RecipeDuplicateSupport.code(dao.recipeById(keeper)!!))
        } finally { db.close() }
    }

    @Test fun differentBarcodesAndUnscalableMealOverridesAreNeverRemoved(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val keeper = dao.saveImportedRecipe(QuickUseSupport.productRecipe(product),
                listOf(ScannedProductMealSupport.ingredient(product, 100f, "g")))
            val other = product.copy(barcode = "2345678901234")
            val otherId = dao.saveImportedRecipe(QuickUseSupport.productRecipe(other),
                listOf(ScannedProductMealSupport.ingredient(other, 100f, "g")))
            assertNotEquals(keeper, otherId)
            val variant = ScannedProductMealSupport.recipe(product, 20f, "g")
            val variantId = dao.saveImportedRecipe(variant, listOf(ScannedProductMealSupport.ingredient(product, 20f, "g")))
            val meal = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Przekąska",
                recipeId = variantId, recipeTitle = variant.title, calories = 113))
            dao.insertIngredient(RecipeIngredientEntity(recipeId = -meal, foodName = "Override", quantity = 10f))
            assertEquals(RecipeMergeResult(0, 2), dao.mergeReviewedRecipes(keeper, listOf(otherId, variantId), emptySet()))
            assertEquals(variantId, dao.mealById(meal)!!.recipeId)
            assertEquals(3, dao.getAllRecipes().first().size)
        } finally { db.close() }
    }
    @Test fun bulkReviewedGroupsKeepProtectedEntriesAndUnrelatedData(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            fun dish(title: String) = RecipeEntity(title = title, description = "", ingredients = "Ryż — 80 g",
                instructions = "", calories = 130, protein = 2, carbs = 25, fat = 1, category = "Obiad")
            val a = dao.insertRecipe(dish("A")); val b = dao.insertRecipe(dish("A"))
            val c = dao.insertRecipe(dish("B")); val d = dao.insertRecipe(dish("B"))
            val other = dao.insertRecipe(dish("B").copy(calories = 230))
            val result = dao.mergeReviewedGroups(mapOf(a to listOf(b), c to listOf(d, other)), setOf(d))
            assertEquals(RecipeMergeResult(1, 2), result)
            assertEquals(setOf(a, c, d, other), dao.getAllRecipes().first().map { it.id }.toSet())
        } finally { db.close() }
    }
}
