package com.example

import android.app.Application
import android.os.Looper
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.IngredientSubstitutionSupport
import com.example.viewmodel.SubstituteCandidate
import com.example.viewmodel.ShoppingWeekSupport
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecipePlannerFastSaveTest {
    @Test fun oneImportedServingIsCommittedAndConfirmedWhileShoppingIsBlocked() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val draft = RecipeEntity(title = "Test gulaszu rybnego", description = "Porcje: 6",
            ingredients = "Dorsz testowy — 600 g", instructions = "Ugotuj", calories = 184,
            protein = 25, carbs = 12, fat = 4, category = "Kolacja", source = "Cookidoo")
        val recipeId = runBlocking(Dispatchers.IO) {
            dao.saveImportedRecipe(draft, listOf(RecipeIngredientEntity(recipeId = 0,
                foodName = "Dorsz testowy", grams = 600f)))
        }
        val vm = DietaViewModel(app)
        val shopLock = DietaViewModel::class.java.getDeclaredField("shoppingMutex").apply { isAccessible = true }.get(vm) as Mutex
        assertTrue(shopLock.tryLock())
        var locked = true
        try {
            val date = LocalDate.now().plusDays(15)
            val result = AtomicReference<Pair<Boolean, String?>?>()
            vm.addMealPlan(date.toString(), "Kolacja", draft.copy(id = recipeId), 1f) { saved, error ->
                result.set(saved to error)
            }
            waitFor { result.get() != null }
            assertEquals(true to null, result.get())
            val meal = runBlocking(Dispatchers.IO) {
                dao.getAllMealPlans().first().single { it.recipeId == recipeId && it.dayOfWeek == date.toString() }
            }
            assertEquals("Kolacja", meal.mealType)
            assertEquals(1f, meal.servings, 0.0001f)
            assertEquals(184, meal.calories)
            assertTrue(shopLock.isLocked)

            shopLock.unlock()
            locked = false
            val week = ShoppingWeekSupport.start(date).toString()
            waitFor {
                runBlocking(Dispatchers.IO) { dao.getAllShoppingItems().first() }.any {
                    it.weekStart == week && it.itemName.equals("Dorsz testowy", ignoreCase = true) && it.amount.contains("100")
                }
            }
        } finally {
            vm.viewModelScope.cancel()
            if (locked) shopLock.unlock()
        }
    }

    @Test fun enteredDecimalServingSmallerThanAQuarterIsSavedAsEntered() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val draft = RecipeEntity(title = "Naleśniki testowe", description = "Porcje: 14 sztuk",
            ingredients = "Mleko — 850 g\nMąka — 350 g", instructions = "", calories = 186,
            protein = 7, carbs = 22, fat = 8, category = "Śniadanie", source = "Cookidoo")
        val recipeId = runBlocking(Dispatchers.IO) { dao.insertRecipe(draft) }
        val vm = DietaViewModel(app)
        try {
            val date = LocalDate.now().plusDays(3).toString()
            val portions = com.example.viewmodel.MealPlannerSupport.parseServingInput("0,143")!!
            val result = AtomicReference<Boolean?>()
            vm.addMealPlan(date, "Śniadanie", draft.copy(id = recipeId), portions) { saved, _ -> result.set(saved) }
            waitFor { result.get() != null }
            assertEquals(true, result.get())
            val persisted = runBlocking(Dispatchers.IO) {
                dao.getAllMealPlans().first().single { it.recipeId == recipeId }
            }
            assertEquals(.143f, persisted.servings, .00001f)
            assertEquals(27, persisted.calories)
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test fun copyPreservesServingsAndOverridesAndConfirmsBeforeShoppingRefresh() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now()
        val destination = today.plusDays(12)
        val original = runBlocking(Dispatchers.IO) {
            val recipeId = dao.insertRecipe(RecipeEntity(title = "Sałatka do skopiowania",
                ingredients = "Ryż — 80 g", description = "", instructions = "Wymieszaj",
                calories = 280, protein = 7, carbs = 55, fat = 3, category = "Obiad"))
            val id = dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.toString(), mealType = "Obiad",
                recipeId = recipeId, recipeTitle = "Sałatka do skopiowania", servings = 1.5f,
                calories = 360, isCompleted = true, completedDate = today.toString()))
            dao.insertIngredient(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                existingId = 0, mealPlanId = id, originalIngredientName = "Ryż", originalBaseQuantity = 80f,
                originalUnit = "g", candidate = SubstituteCandidate("Kasza"),
                baseQuantityPerServing = 70f, unit = "g",
            ))
            dao.mealById(id)!!
        }
        val vm = DietaViewModel(app)
        val shopLock = DietaViewModel::class.java.getDeclaredField("shoppingMutex").apply { isAccessible = true }.get(vm) as Mutex
        assertTrue(shopLock.tryLock())
        try {
            val result = AtomicReference<List<String?>?>()
            vm.copyMeals(listOf(original.id), destination.toString(), "Kolacja") { result.set(listOf(it)) }
            waitFor { result.get() != null }
            assertEquals(listOf<String?>(null), result.get())
            assertTrue(shopLock.isLocked)
            runBlocking(Dispatchers.IO) {
                assertEquals(original, dao.mealById(original.id))
                val copied = dao.getAllMealPlans().first().single { it.dayOfWeek == destination.toString() }
                assertEquals("Kolacja", copied.mealType)
                assertEquals(original.servings, copied.servings, 0.0001f)
                assertEquals(original.calories, copied.calories)
                assertFalse(copied.isCompleted)
                assertNull(copied.completedDate)
                val sub = IngredientSubstitutionSupport.getSubstitutionsForMeal(copied.id, dao.ingredientsByRecipeId(-copied.id)).single()
                assertEquals("Kasza", sub.replacementName)
                assertEquals(70f, sub.baseQuantityPerServing, 0.0001f)
            }
        } finally {
            vm.viewModelScope.cancel()
            shopLock.unlock()
        }
    }

    private fun waitFor(ready: () -> Boolean) {
        val deadline = System.nanoTime() + 8_000_000_000L
        while (System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            if (ready()) return
            Thread.sleep(10)
        }
        fail("Timed out while waiting for the committed planner operation.")
    }
}
