package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.IngredientSubstitutionSupport
import com.example.viewmodel.MealUndoStore
import com.example.viewmodel.SubstituteCandidate
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class MealProductUndoTest {
    private fun makeDatabase() = Room.inMemoryDatabaseBuilder(
        ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java
    ).build()

    private fun recipe() = RecipeEntity(
        title = "Owsianka", description = "Porcje: 1", ingredients = "Płatki — 100 g",
        instructions = "Ugotuj.", calories = 100, protein = 10, carbs = 13, fat = 2, category = "Śniadanie"
    )

    @Test fun undoNewProductRemovesOnlyItsPlanEntry() = runBlocking {
        val db = makeDatabase()
        try {
            val dao = db.dietaDao()
            val undo = MealUndoStore(db)
            val id = dao.insertRecipe(recipe())
            fun meal(day: String) = MealPlanEntity(dayOfWeek = day, mealType = "Śniadanie",
                recipeId = id, recipeTitle = "Owsianka", calories = 100)
            val earlier = dao.insertMealPlan(meal("2026-12-03"))
            val added = undo.addMeal("Produkt zapisany w jadłospisie") { dao.insertMealPlan(meal("2026-12-04")) }
            assertEquals("Produkt zapisany w jadłospisie", undo.label.value)
            assertTrue(undo.undo(undo.entries.value.single().id))
            assertNull(dao.mealPlanById(added))
            assertNotNull(dao.mealPlanById(earlier))
            assertNotNull(dao.recipeById(id))
            assertFalse(undo.undo())
        } finally { db.close() }
    }

    @Test fun slotProductsBuildOneMealAndUndoOnlyTheAddedIngredient() = runBlocking {
        val db = makeDatabase()
        try {
            val dao = db.dietaDao()
            val undo = MealUndoStore(db)
            val day = "2026-12-27"
            fun candidate(name: String) = SubstituteCandidate(name = name, caloriesPer100g = 100f,
                proteinPer100g = 10f, carbsPer100g = 10f, fatPer100g = 2f)
            suspend fun add(name: String, qty: Float, category: String = "Śniadanie"): Long {
                val product = candidate(name)
                return undo.addProductToSlot(day, category, product, qty, "g") {
                    dao.addScannedProductMeal(com.example.viewmodel.ScannedProductMealSupport.recipe(product, qty, "g"),
                        com.example.viewmodel.ScannedProductMealSupport.ingredient(product, qty, "g"), day, category)
                }
            }
            val breakfast = add("Jogurt", 100f)
            assertEquals(breakfast, add("Banan", 50f))
            assertEquals(150, dao.mealPlanById(breakfast)!!.calories)
            assertEquals(1, dao.getAllMealPlans().first().size)
            val bananaUndo = undo.entries.value.first().id
            val lunch = add("Ryż", 100f, "Obiad")
            assertNotEquals(breakfast, lunch)
            assertTrue(undo.undo(bananaUndo))
            assertEquals(100, dao.mealPlanById(breakfast)!!.calories)
            assertTrue(dao.ingredientsForRecipeDirect(-breakfast).isEmpty())
            assertEquals(100, dao.mealPlanById(lunch)!!.calories)
        } finally { db.close() }
    }

    @Test fun slotCorrectionKeepsExistingFinishTimeAndDoesNotModifyRecipe() = runBlocking {
        val db = makeDatabase()
        try {
            val dao = db.dietaDao()
            val undo = MealUndoStore(db)
            val day = "2026-12-27"
            val id = dao.saveImportedRecipe(recipe(), listOf(RecipeIngredientEntity(
                recipeId = 0, foodName = "Płatki", quantity = 100f, grams = 100f,
                caloriesPer100g = 100f, proteinPer100g = 10f, carbsPer100g = 13f, fatPer100g = 2f)))
            val finish = java.time.Instant.parse("2026-12-27T11:27:00Z").toEpochMilli()
            val mealId = dao.insertMealPlan(MealPlanEntity(dayOfWeek = day, mealType = "Śniadanie",
                recipeId = id, recipeTitle = "Owsianka", calories = 100, isCompleted = true,
                completedDate = day, completedAtMillis = finish))
            val selected = undo.addProductToSlot(day, "Śniadanie", SubstituteCandidate("Orzechy",
                caloriesPer100g = 500f, proteinPer100g = 20f, carbsPer100g = 10f, fatPer100g = 40f), 10f, "g") {
                error("Nie wolno tworzyć drugiego śniadania.")
            }
            assertEquals(mealId, selected)
            val updated = dao.mealPlanById(mealId)!!
            assertTrue(updated.isCompleted)
            assertEquals(finish, updated.completedAtMillis)
            assertEquals(150, updated.calories)
            assertEquals(100, dao.recipeById(id)!!.calories)
        } finally { db.close() }
    }

    @Test fun undoIngredientPreservesLaterIngredientAndCompletedStatus() = runBlocking {
        val db = makeDatabase()
        try {
            val dao = db.dietaDao()
            val undo = MealUndoStore(db)
            val recipeId = dao.saveImportedRecipe(recipe(), listOf(RecipeIngredientEntity(
                recipeId = 0, foodName = "Płatki", grams = 100f, quantity = 100f, unit = "g",
                caloriesPer100g = 100f, proteinPer100g = 10f, carbsPer100g = 13f, fatPer100g = 2f
            )))
            val mealId = dao.insertMealPlan(MealPlanEntity(dayOfWeek = "2026-12-04", mealType = "Śniadanie",
                recipeId = recipeId, recipeTitle = "Owsianka", calories = 100))
            suspend fun add(name: String) {
                undo.addIngredient(mealId, "Produkt zapisany w posiłku") {
                    dao.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                        mealPlanId = mealId, originalIngredientName = IngredientSubstitutionSupport.EXTRA_PREFIX + name,
                        originalBaseQuantity = 0f, originalUnit = "g",
                        candidate = SubstituteCandidate(name = name, caloriesPer100g = 50f,
                            proteinPer100g = 3f, carbsPer100g = 9f, fatPer100g = 1f),
                        baseQuantityPerServing = 100f, unit = "g"
                    ))
                }
            }
            add("Jabłko")
            val firstAction = undo.entries.value.single().id
            add("Gruszka")
            dao.updateMealPlan(dao.mealPlanById(mealId)!!.copy(isCompleted = true))
            assertTrue(undo.undo(firstAction))
            val remaining = IngredientSubstitutionSupport.getSubstitutionsForMeal(mealId, dao.ingredientsForRecipeDirect(-mealId))
            assertEquals(listOf("Gruszka"), remaining.map { it.replacementName })
            assertTrue(dao.mealPlanById(mealId)!!.isCompleted)
            assertEquals(150, dao.mealPlanById(mealId)!!.calories)
        } finally { db.close() }
    }
}
