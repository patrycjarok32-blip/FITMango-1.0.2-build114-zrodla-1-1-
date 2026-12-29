package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.ui.screens.MealPlanScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportsSupport
import com.example.viewmodel.SportsViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EffectsAuditMealDayNavigationUiTest {
    @get:Rule val compose = createComposeRule()
    private var viewModel: DietaViewModel? = null
    private var sportViewModel: SportsViewModel? = null

    @After fun stop() {
        viewModel?.viewModelScope?.cancel()
        sportViewModel?.viewModelScope?.cancel()
    }

    @Test fun generationDialogReportsTheLargerLibraryAndKeepsEachActionSeparate() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        val dao = db.dietaDao()
        val today = LocalDate.now().toString()
        val ids = runBlocking(Dispatchers.IO) {
            db.clearAllTables()
            val breakfasts = listOf("Śniadanie", "II śniadanie", "Kolacja")
            val all = List(12) { "Obiad" } + breakfasts
            all.mapIndexed { index, slot ->
                val title = "Danie testowe $index"
                val id = dao.insertRecipe(RecipeEntity(title = title, description = "",
                    ingredients = "Ryż, warzywa", instructions = "Ugotuj", calories = 500,
                    protein = 25, carbs = 50, fat = 12, category = slot))
                if (index == 0 || index >= 12) dao.insertMealPlan(MealPlanEntity(dayOfWeek = today,
                    mealType = slot, recipeId = id, recipeTitle = title, calories = 500))
                id
            }
        }
        SportsSupport.write(app, SportsData())
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.recipes.value.count { it.id in ids } == ids.size &&
                vm.mealPlans.value.count { it.recipeId in ids } == 4
        }
        compose.onNodeWithTag("mango_meals_art").assertIsDisplayed()
        compose.onNodeWithContentDescription("Uzupełnij brakujące posiłki z moich przepisów").performClick()
        compose.onNodeWithText("Generuj z moich przepisów").assertExists()
        compose.waitUntil(15_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithText("Potrawy z zapisanymi kaloriami: ", substring = true)
                .fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Potrawy z zapisanymi kaloriami: 15.", substring = true).assertExists()
        val actions = listOf("Uzupełnij ten dzień", "Wygeneruj ponownie", "Uzupełnij 3 dni", "Uzupełnij 7 dni", "Anuluj")
        val bounds = actions.map { label -> compose.onNodeWithText(label).assertIsDisplayed().fetchSemanticsNode().boundsInRoot }
        bounds.zipWithNext().forEach { (upper, lower) -> assertTrue("Dialog actions overlap", upper.bottom <= lower.top) }
        compose.onNodeWithText("Anuluj").performClick()
        compose.onNodeWithText("Generuj z moich przepisów").assertDoesNotExist()
    }

    @Test fun targetEntryDateSelectsOnlyThatDayAndIsConsumedExactlyOnce() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        val dao = db.dietaDao()
        val today = LocalDate.now()
        val historical = today.minusDays(2).toString()
        val (historicalId, todayId) = runBlocking(Dispatchers.IO) {
            db.clearAllTables()
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = historical, mealType = "Obiad",
                recipeTitle = "Posiłek do audytu", calories = 400)) to
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.toString(), mealType = "Obiad",
                    recipeTitle = "Dzisiejszy posiłek", calories = 450))
        }
        SportsSupport.write(app, SportsData())
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        // Same contract as the Planner destination in NavGraph: a target-entry
        // SavedStateHandle carries a date and clears it after the screen selects it.
        val entry = SavedStateHandle(mapOf("effects_audit_day" to historical))
        val auditDay = entry.getStateFlow<String?>("effects_audit_day", null)
        var consumptionCount = 0
        compose.setContent { MojaDietaAiTheme {
            val requested by auditDay.collectAsStateWithLifecycle()
            MealPlanScreen(vm, sport, auditDate = requested, onAuditDateOpened = {
                consumptionCount++
                entry.set<String?>("effects_audit_day", null)
            })
        } }
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.id == historicalId } &&
                vm.mealPlans.value.any { it.id == todayId } && auditDay.value == null
        }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planned_meal_card_$historicalId"))
        compose.onNodeWithTag("planned_meal_card_$historicalId").assertExists()
        compose.onNodeWithTag("planned_meal_card_$todayId").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, consumptionCount); assertNull(entry.get<String>("effects_audit_day")) }

        // Returning to today must not reapply the already consumed historic request.
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToIndex(0)
        compose.onNodeWithText("Dziś").performClick()
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planned_meal_card_$todayId"))
        compose.onNodeWithTag("planned_meal_card_$historicalId").assertDoesNotExist()
        compose.runOnIdle { assertEquals(1, consumptionCount) }

        // A later, explicit audit navigation may request that date again.
        compose.runOnIdle { entry["effects_audit_day"] = historical }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planned_meal_card_$historicalId"))
        compose.onNodeWithTag("planned_meal_card_$todayId").assertDoesNotExist()
        compose.runOnIdle { assertEquals(2, consumptionCount); assertNull(entry.get<String>("effects_audit_day")) }
    }
}
