package com.example

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppDatabase
import com.example.data.RecipeEntity
import com.example.ui.screens.NutritionFixScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class NutritionFixScreenTest {
    @get:Rule val compose = createComposeRule()

    @Test fun directCheckOpensLabelEditorAndPersistsOnlyProvidedData() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val dao = AppDatabase.getDatabase(app).dietaDao()
        val recipeId = runBlocking(Dispatchers.IO) {
            dao.insertRecipe(RecipeEntity(title = "Test sprawdzania",
                ingredients = "Aaa Produkt XYZZ — 125 ml", description = "", instructions = "",
                calories = 0, protein = 0, carbs = 0, fat = 0, category = "Obiad"))
        }
        val vm = DietaViewModel(app)
        try {
            compose.setContent { MojaDietaAiTheme { NutritionFixScreen(vm, {}) } }
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("nutrition_label_calories").fetchSemanticsNodes().isNotEmpty()
            }
            compose.onNode(hasText("Aaa Produkt XYZZ") and hasAnyAncestor(hasTestTag("nutrition_label_repair"))).assertExists()
            compose.onNodeWithTag("save_nutrition_label").assertIsNotEnabled()
            compose.onNodeWithTag("nutrition_label_calories").performTextInput("123,5")
            compose.onNodeWithTag("save_nutrition_label").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(15_000) {
                compose.onAllNodesWithTag("nutrition_label_repair").fetchSemanticsNodes().isEmpty()
            }
            val row = runBlocking(Dispatchers.IO) { dao.ingredientsForRecipeDirect(recipeId).single() }
            assertEquals("ml", row.unit)
            assertEquals(125f, row.quantity, 0.001f)
            assertEquals(123.5f, row.caloriesPer100g, 0.001f)
            assertEquals(-1f, row.proteinPer100g, 0.001f)
        } finally {
            vm.viewModelScope.cancel()
        }
    }
}
