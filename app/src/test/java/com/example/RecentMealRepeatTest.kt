package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.IngredientSubstitutionSupport
import com.example.viewmodel.MealConvenienceSupport
import com.example.viewmodel.RecentMealRepeatSupport
import com.example.viewmodel.SubstituteCandidate
import com.example.viewmodel.SubstituteOptionMode
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecentMealRepeatTest {
    private val today = LocalDate.parse("2026-12-04")
    private fun row(id: Long, date: String, slot: String = "Śniadanie", recipeId: Long = 1) =
        MealPlanEntity(id = id, dayOfWeek = date, mealType = slot, recipeId = recipeId,
            recipeTitle = "Owsianka", servings = 1f, calories = 270)

    @Test fun showsOnlyRecentMealsWithARecipeAndAnOpenSlot() {
        val breakfast = row(2, "2026-12-03")
        val earlyLunch = row(3, "2026-12-03", "Drugie śniadanie")
        val dinner = row(4, "2026-12-03", "Kolacja")
        val suggestions = RecentMealRepeatSupport.suggestions(listOf(
            row(1, "2026-12-02"), breakfast, earlyLunch, dinner,
            row(5, "2026-12-04", "Kolacja"), row(6, "2026-11-26", "Przekąska"),
            row(7, "2026-12-02", "Obiad", recipeId = 99), row(8, "Czwartek", "Obiad"),
            row(9, "2026-12-05", "Obiad")
        ), setOf(1L), today)
        assertEquals(listOf(breakfast, earlyLunch), suggestions.map { it.meal })
        assertEquals(listOf("Śniadanie", "II śniadanie"), suggestions.map { it.slot })
    }

    @Test fun portionInputAcceptsPolishDecimalsAndRejectsInvalidValues() {
        assertEquals(1.25f, RecentMealRepeatSupport.parseServings(" 1,25 ")!!, 0f)
        listOf("", "0", "-1", "NaN", "Infinity", "1001").forEach {
            assertNull(it, RecentMealRepeatSupport.parseServings(it))
        }
    }

    @Test fun scalesAnOldMealTotalIfTheRecipeHasNoEnergyData() {
        val meal = row(1, "2026-12-03").copy(servings = 2f, calories = 400)
        val source = RecentMealRepeatSupport.suggestions(listOf(meal), setOf(1L), today).single()
        val recipe = RecipeEntity(id = 1L, title = "Owsianka", description = "", ingredients = "",
            instructions = "", calories = 0, protein = 0, carbs = 0, fat = 0, category = "Śniadanie")
        assertEquals(100, RecentMealRepeatSupport.entry(source, recipe, emptyList(), today, .5f).meal.calories)
    }

    @Test fun addsAnUncompletedCopyWithNewPortionAndIndependentOverrides(): Unit = runBlocking {
        val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), AppDatabase::class.java).build()
        try {
            val dao = db.dietaDao()
            val recipe = RecipeEntity(title = "Owsianka", description = "Porcje: 1", ingredients = "Płatki — 40 g",
                instructions = "Ugotuj.", calories = 270, protein = 10, carbs = 50, fat = 4,
                category = "Śniadanie")
            val recipeId = dao.saveImportedRecipe(recipe, emptyList())
            val sourceId = dao.insertMealPlan(row(0, "2026-12-03", recipeId = recipeId)
                .copy(isCompleted = true, completedDate = "2026-12-03"))
            val substitution = IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                mealPlanId = sourceId, originalIngredientName = "Płatki", originalBaseQuantity = 40f, originalUnit = "g",
                candidate = SubstituteCandidate(name = "Płatki jaglane", caloriesPer100g = 300f,
                    proteinPer100g = 10f, carbsPer100g = 50f, fatPer100g = 5f, source = SubstituteOptionMode.LOCAL_DATABASE),
                baseQuantityPerServing = 60f, unit = "g"
            )
            dao.insertIngredient(substitution)
            dao.insertIngredient(RecipeIngredientEntity(recipeId = -sourceId, foodName = MealConvenienceSupport.BATCH_WEIGHT,
                quantity = 200f, grams = 200f))
            val meals = dao.getAllMealPlans().first()
            val suggestion = RecentMealRepeatSupport.suggestions(meals, setOf(recipeId), today).single()
            val entry = RecentMealRepeatSupport.entry(suggestion, recipe.copy(id = recipeId),
                dao.ingredientsByRecipeId(-sourceId), today, 1.5f)
            val id = dao.insertSavedMeals(listOf(entry), null).single()
            val saved = dao.mealById(id)!!
            val stored = dao.ingredientsByRecipeId(-id)
            val override = stored.mapNotNull(IngredientSubstitutionSupport::decodeMealSubstitutionEntity).single()
            assertEquals("2026-12-04", saved.dayOfWeek)
            assertEquals("Śniadanie", saved.mealType)
            assertEquals(recipeId, saved.recipeId)
            assertEquals(1.5f, saved.servings, 0f)
            assertFalse(saved.isCompleted)
            assertNull(saved.completedDate)
            assertEquals("Płatki jaglane", override.replacementName)
            assertEquals(60f, override.baseQuantityPerServing, 0f)
            assertEquals(90f, override.baseQuantityPerServing * saved.servings, 0f)
            assertEquals(270, saved.calories)
            assertEquals(300f, stored.single { it.foodName == MealConvenienceSupport.BATCH_WEIGHT }.grams, 0f)
            assertEquals(meals.single(), dao.mealById(sourceId))
            assertTrue(RecentMealRepeatSupport.suggestions(dao.getAllMealPlans().first(), setOf(recipeId), today).isEmpty())
        } finally { db.close() }
    }
}
