package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.ui.components.DailyDietQualityAssistant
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
@Config(sdk = [36], qualifiers = "w390dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DietQualityAssistantUiTest {
    @get:Rule val compose = createComposeRule()
    private var viewModel: DietaViewModel? = null
    private var sportViewModel: SportsViewModel? = null

    @After fun stop() {
        viewModel?.viewModelScope?.cancel()
        sportViewModel?.viewModelScope?.cancel()
    }

    @Test fun plannerShowsOneInlineAssistantAndWholeMealDetailsWithoutChangingRows() {
        val date = LocalDate.now().toString()
        val app = ApplicationProvider.getApplicationContext<Application>()
        val db = AppDatabase.getDatabase(app)
        val dao = db.dietaDao()
        val ids = runBlocking(Dispatchers.IO) {
            db.clearAllTables()
            fun recipe(title: String, p: Int) = RecipeEntity(title = title, description = "",
                ingredients = "", instructions = "", calories = 200, protein = p, carbs = 25, fat = 5,
                category = "Śniadanie")
            val first = dao.insertRecipe(recipe("Własny posiłek A", 20))
            val second = dao.insertRecipe(recipe("Własny posiłek B", 10))
            listOf(
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Śniadanie", recipeId = first,
                    recipeTitle = "Własny posiłek A", calories = 200, isCompleted = true, completedDate = date)),
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Śniadanie", recipeId = second,
                    recipeTitle = "Własny posiłek B", calories = 200))
            )
        }
        SportsSupport.write(app, SportsData())
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        // Wait for both Room streams before checking the composed daily report;
        // this avoids starting from an incomplete nutrition snapshot.
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.waitUntil(15_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.count { it.id in ids } == 2 &&
                vm.recipes.value.count { it.title == "Własny posiłek A" || it.title == "Własny posiłek B" } == 2
        }
        try {
            compose.waitUntil(10_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                compose.onAllNodesWithTag("diet_quality_assistant").fetchSemanticsNodes().isNotEmpty()
            }
        } catch (e: Throwable) {
            println("DIET_DATE=${vm.currentDate.value}, fixture=$date")
            println(compose.onRoot(useUnmergedTree = true).printToString())
            throw e
        }
        val before = vm.mealPlans.value.filter { it.id in ids }
        compose.onAllNodesWithTag("diet_quality_assistant").assertCountEquals(1)
        compose.onNodeWithTag("diet_quality_coverage").assertTextContains("1/1", substring = true)
        compose.onNodeWithTag("diet_quality_fiber").assertDoesNotExist()
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("diet_quality_details"))
        compose.onNodeWithTag("diet_quality_details").performClick()
        compose.onNodeWithTag("diet_quality_meal_0")
            .assertTextContains("Śniadanie • częściowo zjedzone: 20 g • cały posiłek: 30 g")
        compose.onNodeWithTag("diet_quality_fiber").assertTextContains("brak odczytu", substring = true)
        compose.onNodeWithTag("diet_quality_meal_1").assertDoesNotExist()
        compose.onNodeWithTag("diet_quality_details").performClick()
        compose.onNodeWithTag("diet_quality_meal_0").assertDoesNotExist()
        compose.runOnIdle { assertEquals(before, vm.mealPlans.value.filter { it.id in ids }) }
    }

    @Test fun dietBreakDoesNotRenderAssistantOrPromptForApproval() {
        val today = LocalDate.now()
        compose.setContent { MojaDietaAiTheme {
            Column {
                DailyDietQualityAssistant(today, listOf(MealPlanEntity(id = 1,
                    dayOfWeek = today.toString(), mealType = "Obiad", recipeTitle = "Posiłek", calories = 100)),
                    emptyList(), emptyList(), 100, paused = true)
            }
        } }
        compose.onNodeWithTag("diet_quality_assistant").assertDoesNotExist()
        compose.onNodeWithTag("diet_quality_advice").assertDoesNotExist()
    }
}
