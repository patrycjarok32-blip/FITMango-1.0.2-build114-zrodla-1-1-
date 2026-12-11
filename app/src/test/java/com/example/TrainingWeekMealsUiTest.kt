package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.ui.screens.MealPlanScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportsSupport
import com.example.viewmodel.SportsViewModel
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h900dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TrainingWeekMealsUiTest {
    @get:Rule val compose = createComposeRule()
    private var viewModel: DietaViewModel? = null
    private var sportViewModel: SportsViewModel? = null

    @Before fun isolatePlannerFixtures() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        runBlocking(Dispatchers.IO) { AppDatabase.getDatabase(app).clearAllTables() }
        SportsSupport.write(app, SportsData())
    }

    @After fun stopPlanner() {
        viewModel?.viewModelScope?.cancel()
        sportViewModel?.viewModelScope?.cancel()
    }

    @Test fun proposalsFollowWorkoutInPlannerButNeverSaveOnTheirOwn() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val date = LocalDate.now().toString()
        val dinner = RecipeEntity(title = "Testowa kolacja sportowa", description = "",
            ingredients = "Ryż", instructions = "Ugotuj.", calories = 450,
            protein = 10, carbs = 80, fat = 4, category = "Kolacja")
        val (dinnerId, originalId) = runBlocking(Dispatchers.IO) {
            dao.insertRecipe(dinner) to dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = "Zapisany obiad testowy", servings = .5f, calories = 500))
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        val run = SportPlan(date, "Long Run testowy", false, category = "Cardio")
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("training_week_toggle"))
        compose.onNodeWithTag("training_week_toggle").performClick()
        waitFor(hasTestTag("training_week_suggestion_$dinnerId"))
        compose.runOnIdle { sport.saveTrainingWeek(listOf(run)) {} }
        compose.waitUntil(10_000) { sport.data.value.plans.any { it.title == run.title } }
        waitFor(hasText("Long Run testowy", substring = true))
        waitFor(hasText("Cardio: pierwszeństwo", substring = true))
        assertEquals(before, runBlocking(Dispatchers.IO) { dao.mealPlansDirect() })

        compose.onNodeWithTag("training_week_review").performScrollTo().performClick()
        compose.onNodeWithTag("training_week_save").performClick()
        waitFor(hasText("Posiłki dodane:", substring = true))
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertEquals(before.single { it.id == originalId }, after.single { it.id == originalId })
        val savedDinner = after.single { it.dayOfWeek == date && it.recipeId == dinnerId }
        assertEquals("Kolacja", savedDinner.mealType)
        assertEquals(1f, savedDinner.servings, 0f)
        val duplicate = runBlocking(Dispatchers.IO) {
            dao.insertTrainingWeekMeals(listOf(savedDinner.copy(id = 0L)))
        }
        assertEquals(0, duplicate)
    }

    @Test fun addsJustTheSelectedTrainingRecipeToTheDisplayedDateAndMeal() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val date = LocalDate.now().toString()
        fun recipe(title: String, category: String) = RecipeEntity(
            title = title, description = "", ingredients = "Ryż", instructions = "Ugotuj.",
            calories = 450, protein = 20, carbs = 80, fat = 4, category = category,
        )
        val (smoothie, dinner) = runBlocking(Dispatchers.IO) {
            val smoothie = dao.insertRecipe(recipe("Testowy koktajl po treningu", "Przekąska"))
            val dinner = dao.insertRecipe(recipe("Testowa sałatka po treningu", "Kolacja"))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = date, mealType = "Obiad",
                recipeTitle = "Własny obiad", servings = .5f, calories = 500))
            smoothie to dinner
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        SportsSupport.write(app, SportsData(plans = listOf(
            SportPlan(date, "LEGS testowy", false, category = "Siłowy")
        )))
        val vm = DietaViewModel(app).also { viewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("training_week_toggle"))
        compose.onNodeWithTag("training_week_toggle").performClick()
        val addSmoothie = "training_week_add_${date}_II śniadanie_$smoothie"
        val addDinner = "training_week_add_${date}_Kolacja_$dinner"
        waitFor(hasTestTag(addSmoothie))
        compose.onNodeWithTag(addDinner).assertExists()
        assertEquals(before, runBlocking(Dispatchers.IO) { dao.mealPlansDirect() })

        compose.onNodeWithTag(addSmoothie).performScrollTo().performClick()
        waitFor(hasText("Posiłki dodane: 1", substring = true))
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertTrue(after.containsAll(before))
        val added = (after - before.toSet()).single()
        assertEquals(date, added.dayOfWeek)
        assertEquals("II śniadanie", added.mealType)
        assertEquals(smoothie, added.recipeId)
        assertEquals(1f, added.servings, 0f)
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag(addDinner).fetchSemanticsNodes().isNotEmpty() &&
                compose.onAllNodesWithTag(addSmoothie).fetchSemanticsNodes().isEmpty()
        }
    }

    @Test fun generateButtonPrefersADifferentDinnerWithoutChangingSavedMeals() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val today = LocalDate.now()
        val dinner = RecipeEntity(title = "Sałatka z tuńczykiem", description = "",
            ingredients = "Tuńczyk", instructions = "Wymieszaj.", calories = 500,
            protein = 25, carbs = 30, fat = 17, category = "Kolacja")
        val alternativeId = runBlocking(Dispatchers.IO) {
            val previousId = dao.insertRecipe(dinner)
            val nextId = dao.insertRecipe(dinner.copy(title = "Omlet z warzywami", calories = 520))
            dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.minusDays(1).toString(), mealType = "Kolacja",
                recipeId = previousId, recipeTitle = dinner.title, calories = 500))
            for (slot in listOf("Śniadanie", "II śniadanie", "Obiad")) {
                dao.insertMealPlan(MealPlanEntity(dayOfWeek = today.toString(), mealType = slot,
                    recipeTitle = "Zapisany posiłek", calories = 400))
            }
            nextId
        }
        val before = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        val vm = DietaViewModel(app).also { viewModel = it }
        val sport = SportsViewModel(app).also { sportViewModel = it }
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm, sport) } }
        compose.onNodeWithTag("meal_plan_lazy_column").performScrollToNode(hasTestTag("planner_generate_local"))
        compose.onNodeWithTag("planner_generate_local").performClick()
        waitFor(hasText("Generuj z moich przepisów"))
        compose.onNodeWithText("1 dzień").performClick()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            vm.mealPlans.value.any { it.dayOfWeek == today.toString() && it.recipeId == alternativeId }
        }
        val after = runBlocking(Dispatchers.IO) { dao.mealPlansDirect() }
        assertTrue(after.containsAll(before))
        val added = (after - before.toSet()).single()
        assertEquals("Kolacja", added.mealType)
        assertEquals(alternativeId, added.recipeId)
    }

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
