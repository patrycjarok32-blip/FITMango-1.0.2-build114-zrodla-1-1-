package com.example

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.RecipeEntity
import com.example.viewmodel.*
import com.example.ui.components.CookingDialog
import com.example.ui.theme.MojaDietaAiTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class CookingIngredientsTest {
    @get:Rule val compose = createComposeRule()
    private fun recipe() = RecipeEntity(id = 83, title = "Tortilla", description = "",
        ingredients = "Jajka — 100 g\nNasiona chia — 10 g\nOliwa — 5 g\nPomidor — 80 g",
        instructions = "1. Wymieszaj jajka z nasionami chia.\n2. Rozgrzej patelnię z oliwą.\n3. Dodaj jajka.",
        calories = 250, protein = 15, carbs = 5, fat = 20, category = "Śniadanie")

    @Test fun inflectedNamesAreAssociatedWithStepsWithoutInventingQuantitySplits() {
        val recipe = recipe()
        val items = CookingIngredientsSupport.fromRecipe(recipe)
        assertEquals(listOf("Jajka", "Nasiona chia"), CookingIngredientsSupport.forStep("Wymieszaj jajka z nasionami chia.", items).map { it.name })
        assertEquals(listOf("Oliwa"), CookingIngredientsSupport.forStep("Rozgrzej patelnię z oliwą.", items).map { it.name })
        assertTrue(CookingIngredientsSupport.forStep("Odstaw masę na kilka minut.", items).isEmpty())
        assertEquals("Jajka — 100 g", items.first().display)
        assertEquals(items.first(), CookingIngredientsSupport.forStep("Dodaj połowę jajek.", items).single())
        val replaced = CookingIngredientsSupport.fromMeal(listOf(ResolvedMealIngredientItem(
            displayLine = "- Mleko owsiane — 500 ml", ingredientName = "Mleko owsiane", quantityForMeal = 500f,
            unit = "ml", originalIngredientName = "Mleko krowie", originalBaseQuantity = 250f, originalUnit = "ml")))
        assertEquals("Mleko owsiane — 500 ml", replaced.single().display)
        assertEquals(replaced, CookingIngredientsSupport.forStep("Wlej mleko krowie.", replaced))
        assertEquals("Jajka — 100 g\nNasiona chia — 10 g\nOliwa — 5 g\nPomidor — 80 g", recipe.ingredients)
    }

    @Test fun usedChecksStayWithTheStepAndTimerIsRemoved() {
        compose.setContent { MojaDietaAiTheme { CookingDialog(recipe()) {} } }
        compose.onNodeWithTag("cooking_check_0").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("cooking_complete_step").performScrollTo().performClick()
        compose.onNodeWithTag("cooking_check_1").performScrollTo().assertIsOn()
        compose.onNodeWithTag("cooking_next").performClick()
        compose.onNodeWithTag("cooking_check_2").performScrollTo().assertIsOff()
        compose.onNodeWithTag("cooking_next").performClick()
        compose.onNodeWithTag("cooking_check_0").performScrollTo().assertIsOff()
        compose.onNodeWithTag("cooking_previous").performClick()
        compose.onNodeWithTag("cooking_previous").performClick()
        compose.onNodeWithTag("cooking_check_0").performScrollTo().assertIsOn()
        compose.onNodeWithText("Minutnik").assertDoesNotExist()
    }
    @Test fun explicitHalfIsComputedFromTheIngredientQuantity() {
        val oats = CookingIngredient("oats", "Płatki owsiane", "Płatki owsiane — 60 g", quantity = 60f, unit = "g")
        assertEquals(listOf(oats), CookingIngredientsSupport.forStep("1/2 płatków zmiel na mąkę.", listOf(oats)))
        assertEquals("Płatki owsiane — 30 g (½ ilości)", CookingIngredientsSupport.displayForStep("1/2 płatków zmiel na mąkę.", oats))
    }
    @Test fun cookingReplacementKeepsTheStepAndOriginalRecipe() {
        val original = recipe()
        val replacement = SubstituteCandidate("Olej rzepakowy", barcode = "12345678",
            caloriesPer100g = 890f, source = SubstituteOptionMode.BARCODE_SCAN)
        compose.setContent {
            MojaDietaAiTheme {
                CookingDialog(original, replacementPicker = { target, cancel, accept ->
                    AlertDialog(onDismissRequest = cancel, title = { Text("Wymieniasz: ${target.name}") },
                        dismissButton = { TextButton(onClick = cancel) { Text("Anuluj zamianę") } },
                        confirmButton = { TextButton(onClick = { accept(replacement, 8f, "g") }) { Text("Zatwierdź zamiennik") } })
                }) {}
            }
        }
        compose.onNodeWithTag("cooking_check_0").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("cooking_next").performClick()
        compose.onNodeWithTag("cooking_swap_2").performScrollTo().performClick()
        compose.onNodeWithText("Wymieniasz: Oliwa").assertExists()
        compose.onNodeWithText("Anuluj zamianę").performClick()
        compose.onNodeWithTag("cooking_swap_stamp").assertDoesNotExist()
        compose.onNodeWithText("Oliwa — 5 g").assertExists()
        compose.onNodeWithTag("cooking_swap_2").performScrollTo().performClick()
        compose.onNodeWithText("Zatwierdź zamiennik").performClick()
        compose.onNodeWithTag("cooking_step_count").assertTextEquals("Krok 2/3")
        compose.onNodeWithText("Olej rzepakowy — 8 g").assertExists()
        compose.onNodeWithText("Zamiast: Oliwa").assertExists()
        compose.onNodeWithTag("cooking_swap_stamp").assertExists()
        compose.onNodeWithTag("cooking_previous").performClick()
        compose.onNodeWithTag("cooking_check_0").performScrollTo().assertIsOn()
        compose.onNodeWithTag("cooking_next").performClick()
        compose.onNodeWithTag("cooking_swap_stamp").assertDoesNotExist()
        assertTrue(original.ingredients.contains("Oliwa — 5 g"))
    }

    @Test fun replacementEnergyNeverFallsBackToOriginalIngredient() {
        val initial = CookingIngredient("0", "Oliwa", "Oliwa — 0,2 kg", quantity = 0.2f, unit = "kg")
        assertEquals("Oliwa — 200 g", initial.lineForReplacement())
        val replaced = initial.replaceForCooking(SubstituteCandidate("Inny olej", caloriesPer100g = 900f), 50f, "g")
        assertEquals(450, CookingIngredientsSupport.verifiedCalories(listOf(replaced)))
        assertNull(CookingIngredientsSupport.verifiedCalories(listOf(initial.replaceForCooking(
            SubstituteCandidate("Nieznany produkt"), 50f, "g"))))
        assertEquals(listOf(replaced), CookingIngredientsSupport.forStep("Dodaj oliwę.", listOf(replaced)))
    }

}
