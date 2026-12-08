package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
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
        val vm = DietaViewModel(app)
        compose.setContent { MojaDietaAiTheme { MealPlanScreen(vm) } }
        compose.onNodeWithTag("training_week_toggle").performClick()
        waitFor(hasTestTag("training_week_day_$date"))
        compose.onNodeWithTag("training_week_day_$date").performScrollTo().performClick()
        waitFor(hasTestTag("training_week_suggestion_$dinnerId"))
        compose.runOnIdle { SportsSupport.write(app, SportsData(plans = listOf(run))) }
        waitFor(hasText("Long Run testowy"))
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

    private fun waitFor(matcher: SemanticsMatcher) {
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(matcher).fetchSemanticsNodes().isNotEmpty()
        }
    }
}
