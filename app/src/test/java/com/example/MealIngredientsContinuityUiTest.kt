package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.ui.screens.PlannedMealDetailCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.IngredientSubstitutionSupport
import com.example.viewmodel.SubstituteCandidate
import java.util.ArrayDeque
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h1000dp")
class MealIngredientsContinuityUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ingredientRowsRemainVisibleWhileTheEditedMealIsRecalculated() {
        val dispatcher = PausableDispatcher()
        val meal = MealPlanEntity(id = 70, dayOfWeek = "2026-12-08", mealType = "Obiad",
            recipeId = 100, recipeTitle = "Sałatka", calories = 350)
        val recipe = RecipeEntity(id = 100, title = "Sałatka", description = "",
            ingredients = "Ryż — 80 g\nPomidor — 100 g", instructions = "Wymieszaj",
            calories = 350, protein = 7, carbs = 40, fat = 2, category = "Obiad")
        val rows = mutableStateOf(emptyList<RecipeIngredientEntity>())
        compose.setContent { MojaDietaAiTheme {
            PlannedMealDetailCard(meal, recipe, rows.value, "12:00", {}, {}, {}, {}, {}, {}, {}, {}, {},
                detailDispatcher = dispatcher)
        } }
        compose.onNodeWithTag("toggle_meal_details_70").performClick()
        compose.onNodeWithText("- Ryż — 80 g").assertExists()
        compose.onNodeWithText("- Pomidor — 100 g").assertExists()
        compose.runOnIdle {
            dispatcher.paused = true
            rows.value = listOf(IngredientSubstitutionSupport.encodeMealSubstitutionEntity(
                existingId = 0, mealPlanId = 70, originalIngredientName = "Ryż", originalBaseQuantity = 80f,
                originalUnit = "g", candidate = SubstituteCandidate("Kasza gryczana"),
                baseQuantityPerServing = 70f, unit = "g",
            ))
        }
        compose.onNodeWithText("- Ryż — 80 g").assertExists()
        compose.onNodeWithText("- Pomidor — 100 g").assertExists()
        compose.onNodeWithTag("swap_ingredient_70_Ryż").assertIsNotEnabled()
        compose.runOnIdle { dispatcher.resume() }
        compose.onNodeWithText("- Kasza gryczana — 70 g").assertExists()
        compose.onNodeWithText("- Pomidor — 100 g").assertExists()
        compose.onNodeWithTag("swap_ingredient_70_Ryż").assertIsEnabled()
    }

    private class PausableDispatcher : CoroutineDispatcher() {
        private val queue = ArrayDeque<Runnable>()
        var paused = false
        override fun isDispatchNeeded(context: CoroutineContext) = paused
        override fun dispatch(context: CoroutineContext, block: Runnable) { queue.addLast(block) }
        fun resume() {
            paused = false
            while (queue.isNotEmpty()) queue.removeFirst().run()
        }
    }
}
