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

    @Test fun previewCountsOnlyCopiesThatCanActuallyBeMergedAndLeavesDatabaseIntact(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val keeper = dao.saveImportedRecipe(QuickUseSupport.productRecipe(product),
                listOf(ScannedProductMealSupport.ingredient(product, 100f, "g")))
            val variantId = dao.saveImportedRecipe(ScannedProductMealSupport.recipe(product, 20f, "g"),
                listOf(ScannedProductMealSupport.ingredient(product, 20f, "g")))
            val protectedId = dao.saveImportedRecipe(ScannedProductMealSupport.recipe(product, 40f, "g"),
                listOf(ScannedProductMealSupport.ingredient(product, 40f, "g")))
            val legacy = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-29", mealType = "Przekąska",
                recipeId = 0, recipeTitle = product.name, calories = 563))
            val meal = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Przekąska",
                recipeId = variantId, recipeTitle = product.name, calories = 113, isCompleted = true))
            val requested = mapOf(keeper to listOf(variantId, protectedId))
            val before = dao.recipesForPlanner()
            val preview = dao.previewReviewedGroups(requested, setOf(protectedId))
            assertEquals(mapOf(keeper to listOf(variantId)), preview)
            assertEquals(before, dao.recipesForPlanner())
            assertEquals(variantId, dao.mealById(meal)!!.recipeId)
            assertEquals(RecipeMergeResult(1, 0), dao.mergeReviewedGroups(preview, setOf(protectedId)))
            assertEquals(keeper, dao.mealById(meal)!!.recipeId)
            assertEquals(.2f, dao.mealById(meal)!!.servings, .0001f)
            assertEquals(0L, dao.mealById(legacy)!!.recipeId)
            assertNotNull(dao.recipeById(protectedId))
        } finally { db.close() }
    }

    @Test fun protectedAndEditedCopiesRemainButAppearAsOneBrowsableName(): Unit = runBlocking {
        val db = database()
        try {
            val dao = db.dietaDao()
            val rice = product.copy(name = "Ryż basmati", caloriesPer100g = 346f, proteinPer100g = 8f,
                carbsPer100g = 75f, fatPer100g = 1f)
            val keeper = dao.saveImportedRecipe(QuickUseSupport.productRecipe(rice),
                listOf(ScannedProductMealSupport.ingredient(rice, 100f, "g")))
            val variant = dao.saveImportedRecipe(ScannedProductMealSupport.recipe(rice, 70f, "g").copy(imageUrl = "other"),
                listOf(ScannedProductMealSupport.ingredient(rice, 70f, "g")))
            val requested = mapOf(keeper to listOf(variant))
            assertEquals(mapOf(keeper to emptyList<Long>()), dao.previewReviewedGroups(requested, setOf(variant)))
            val groups = RecipeDuplicateSupport.libraryGroups(dao.recipesForPlanner())
            assertEquals(1, groups.size)
            assertEquals(setOf(keeper, variant), groups.single().map { it.id }.toSet())
        } finally { db.close() }
    }

    private inline fun <T> useDb(db: AppDatabase, block: (AppDatabase) -> T): T =
        try { block(db) } finally { db.close() }

    @Test fun chosenVersionSurvivesDatabaseReopenAndBackupWithoutRewritingHistory(): Unit = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val name = "recipe-variant-${System.nanoTime()}.db"
        fun open() = Room.databaseBuilder(context, AppDatabase::class.java, name).build()
        val old = RecipeEntity(title = "Anabolic Whey Matrix", description = "Porcje: 1",
            ingredients = "Odżywka — 25 g", instructions = "", calories = 95,
            protein = 20, carbs = 4, fat = 0, category = "Przekąska", isFavorite = true)
        val preferred = old.copy(ingredients = "Odżywka — 100 g", calories = 380, protein = 79,
            carbs = 16, fat = 1, isFavorite = false)
        var oldId = 0L
        var preferredId = 0L
        var mealId = 0L
        lateinit var meal: MealPlanEntity
        try {
            useDb(open()) { db ->
                val dao = db.dietaDao()
                oldId = dao.insertRecipe(old)
                preferredId = dao.insertRecipe(preferred)
                meal = MealPlanEntity(dayOfWeek = "2026-12-30", mealType = "Przekąska",
                    recipeId = oldId, recipeTitle = old.title, calories = 95, servings = 1f,
                    isCompleted = true, completedDate = "2026-12-30", completedAtMillis = 12345L)
                mealId = dao.insertMealPlan(meal)
                val staleEditor = dao.recipeById(oldId)!!
                assertEquals(1, dao.keepReviewedRecipeVersion(preferredId, listOf(oldId, preferredId)))
                // A stale editor's ordinary update cannot accidentally clear the visibility choice.
                dao.updateRecipe(staleEditor.copy(imageUrl = "new-photo"))
                assertTrue(dao.recipeById(oldId)!!.variantHidden)
            }
            useDb(open()) { db ->
                val dao = db.dietaDao()
                val all = dao.recipesForPlanner()
                assertEquals(2, all.size)
                assertEquals(preferredId, RecipeDuplicateSupport.libraryGroups(all).single().single().id)
                assertTrue(RecipeDuplicateSupport.groups(all).isEmpty())
                assertTrue(dao.recipeById(oldId)!!.isFavorite)
                assertEquals(20, dao.recipeById(oldId)!!.protein)
                assertEquals(meal.copy(id = mealId), dao.mealById(mealId))
                assertEquals(oldId, dao.recipeForMeal(dao.mealById(mealId)!!)!!.id)
                val adapter = com.squareup.moshi.Moshi.Builder()
                    .addLast(com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory()).build()
                    .adapter(com.example.backup.BackupData::class.java)
                val json = adapter.toJson(db.backupDao().snapshot())
                val snapshot = adapter.fromJson(json)!!
                assertTrue(snapshot.recipes.single { it.id == oldId }.variantHidden)
                db.backupDao().restore(snapshot)
                assertTrue(dao.recipeById(oldId)!!.variantHidden)
                assertEquals(meal.copy(id = mealId), dao.mealById(mealId))
                // Pre-existing backups omitted this optional property; all rows start visible.
                val legacy = adapter.fromJson(json.replace(Regex(",\\\"variantHidden\\\":(?:true|false)"), ""))!!
                assertTrue(legacy.recipes.none { it.variantHidden })
                assertEquals(1, dao.setRecipeVariantHidden(oldId, false))
                assertEquals(2, RecipeDuplicateSupport.libraryGroups(dao.recipesForPlanner()).single().size)
                assertEquals(meal.copy(id = mealId), dao.mealById(mealId))
            }
        } finally { context.deleteDatabase(name) }
    }

    @Test fun staleOrDifferentNameReviewCannotHideUnreviewedRecipes(): Unit = runBlocking {
        useDb(database()) { db ->
            val dao = db.dietaDao()
            val row = RecipeEntity(title = "Ryż", description = "", ingredients = "Ryż — 100 g",
                instructions = "", calories = 340, protein = 7, carbs = 75, fat = 1, category = "Obiad")
            val a = dao.insertRecipe(row)
            val b = dao.insertRecipe(row.copy(calories = 230))
            val outsider = dao.insertRecipe(row.copy(title = "Kasza"))
            assertTrue(runCatching { dao.keepReviewedRecipeVersion(a, listOf(a, outsider)) }.isFailure)
            val later = dao.insertRecipe(row.copy(calories = 80))
            assertTrue(runCatching { dao.keepReviewedRecipeVersion(a, listOf(a, b)) }.isFailure)
            assertTrue(dao.recipesForPlanner().none { it.variantHidden })
            assertEquals(2, dao.keepReviewedRecipeVersion(b, listOf(a, b, later)))
            assertFalse(dao.recipeById(outsider)!!.variantHidden)
        }
    }
}
