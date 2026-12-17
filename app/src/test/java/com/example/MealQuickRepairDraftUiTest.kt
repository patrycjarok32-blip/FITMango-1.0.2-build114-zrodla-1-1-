package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.ui.components.MealQuickRepairSheet
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h1000dp")
class MealQuickRepairDraftUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun twoProductChoicesDoNotSaveUntilTheSingleBatchConfirmation() {
        val recipe = RecipeEntity(id = 21, title = "Próbny posiłek", description = "",
            ingredients = "Produkt próbny A — 90 g\nProdukt próbny B — 40 g", instructions = "",
            calories = 0, protein = 0, carbs = 0, fat = 0, category = "Obiad")
        val meal = MealPlanEntity(id = 42, recipeId = 21, recipeTitle = recipe.title,
            dayOfWeek = "2026-12-08", mealType = "Obiad", calories = 0, servings = 2f)
        val detail = MealDetailPresentation.build(meal, recipe, emptyList())
        val staged = mutableStateOf<List<MealRepairPick>>(emptyList())
        val saved = mutableListOf<List<MealRepairPick>>()
        compose.setContent { MojaDietaAiTheme {
            MealQuickRepairSheet(
                detail = detail, catalog = emptyList(), isCurrent = true, staged = staged.value,
                savePicks = { picks, done -> saved.add(picks); done(true, null) },
                onDatabase = { row ->
                    val candidate = SubstituteCandidate(row.ingredient.ingredientName, caloriesPer100g = 130f)
                    val pick = requireNotNull(row.proposedManual(MealRepairSelection(candidate, row.amount!!, "g")))
                    staged.value = staged.value + pick
                },
                onLabel = {}, onRemoveStaged = {}, onClose = {},
            )
        } }
        compose.onAllNodesWithText("Baza").onFirst().performScrollTo().performClick()
        compose.onNodeWithText("Gotowe do zapisu: 1").assertExists()
        compose.onNodeWithText("Baza").performScrollTo().performClick()
        compose.onNodeWithText("Gotowe do zapisu: 2").assertExists()
        compose.runOnIdle { assertTrue(saved.isEmpty()) }
        compose.onNodeWithTag("meal_quick_repair_save").assertIsEnabled().performClick()
        compose.runOnIdle {
            assertEquals(1, saved.size)
            assertEquals(listOf(180f, 80f), saved.single().map { it.quantity })
        }
    }
}
