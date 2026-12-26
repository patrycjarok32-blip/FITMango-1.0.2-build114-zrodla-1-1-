package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.ui.screens.PlannedMealDetailCard
import com.example.ui.theme.MojaDietaAiTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w360dp-h800dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecipeLighteningCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun expandedMealCardOffersLightenAndProteinForThisPortionOnlyOnTap() {
        val recipe = RecipeEntity(id = 2, title = "Zupa dyniowa", description = "",
            ingredients = "Dynia — 200 g", instructions = "Ugotuj.", calories = 200,
            protein = 5, carbs = 30, fat = 3, category = "Obiad")
        val meal = MealPlanEntity(id = 123, dayOfWeek = "2026-12-17", mealType = "Obiad",
            recipeId = recipe.id, recipeTitle = recipe.title, calories = 100, servings = 0.5f)
        var draft: String? = null
        compose.setContent {
            MojaDietaAiTheme {
                PlannedMealDetailCard(meal, recipe, emptyList(), "14:00", {}, {}, {}, {}, {}, {}, {}, {}, {},
                    detailDispatcher = Dispatchers.Unconfined, onLightenRecipe = { draft = it })
            }
        }
        assertNull(draft)
        compose.onNodeWithTag("protein_planned_recipe_123").assertDoesNotExist()
        compose.onNodeWithTag("lighten_planned_recipe_123").assertDoesNotExist()
        compose.onNodeWithTag("toggle_meal_details_123").performClick()
        assertNull(draft)
        compose.onNodeWithTag("protein_planned_recipe_123").assertIsDisplayed().performClick()
        compose.runOnIdle {
            val text = requireNotNull(draft)
            assertTrue(text.contains("Zwiększ ilość białka"))
            assertTrue(text.contains("Zupa dyniowa"))
            assertTrue(text.contains("100 g"))
            assertTrue(text.contains("0.5 porcji"))
        }
        compose.onNodeWithTag("lighten_planned_recipe_123").assertIsDisplayed().performClick()
        compose.runOnIdle {
            val text = requireNotNull(draft)
            assertTrue(text.contains("lżejszą wersję"))
            assertTrue(text.contains("Zupa dyniowa"))
            assertTrue(text.contains("100 g"))
            assertTrue(text.contains("0.5 porcji"))
        }
    }
}
