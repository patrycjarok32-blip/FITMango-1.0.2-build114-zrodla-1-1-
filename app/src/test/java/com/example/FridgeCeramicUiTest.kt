package com.example

import android.content.Context
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.RecipeEntity
import com.example.ui.components.FRIDGE_CONTENTS_KEY
import com.example.ui.components.FridgeRecipesDialog
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.rememberFridgeContents
import com.example.ui.theme.MojaDietaAiTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class FridgeCeramicUiTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val prefs get() = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)

    @Before fun clearDraft() {
        prefs.edit().remove(FRIDGE_CONTENTS_KEY).commit()
    }

    @Test fun shelfUsesOnlySavedProductsAndSelectionSearchesTheLibrary() {
        val entries = listOf(
            recipe(1, "Jajecznica domowa", "Jajka — 2 szt."),
            recipe(2, "Ryż na parze", "Ryż — 100 g"),
        )
        prefs.edit().putString(FRIDGE_CONTENTS_KEY, "jajka, ryż").commit()
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    var pantry by rememberFridgeContents()
                    FridgeRecipesDialog(entries, pantry, { pantry = it }, {}, {})
                }
            }
        }
        compose.onNodeWithTag("fridge_door").performScrollTo().performClick()
        compose.onNodeWithTag("fridge_product_0").performScrollTo().assertTextContains("jajka")
        compose.onNodeWithTag("fridge_product_1").performScrollTo().assertTextContains("ryż")
        compose.onNodeWithTag("fridge_product_2").assertDoesNotExist()
        compose.onNodeWithTag("fridge_product_0").performClick().assertIsOn()
        compose.waitUntil(timeoutMillis = 7_000) {
            compose.onAllNodes(hasText("Jajecznica domowa")).fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("Ryż na parze").assertDoesNotExist()
        compose.onNodeWithTag("fridge_use_all").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 7_000) {
            compose.onAllNodes(hasText("Ryż na parze")).fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals("jajka, ryż", prefs.getString(FRIDGE_CONTENTS_KEY, null))
    }

    @Test fun typingIntoAnEmptyPantryStoresAndAddsTheRealProduct() {
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    var pantry by rememberFridgeContents()
                    FridgeRecipesDialog(emptyList(), pantry, { pantry = it }, {}, {})
                }
            }
        }
        compose.onNodeWithTag("fridge_door").performScrollTo().performClick()
        compose.onNodeWithTag("fridge_product_0").assertDoesNotExist()
        compose.onNodeWithTag("fridge_contents_input").performScrollTo().performTextInput("szpinak")
        compose.onNodeWithTag("fridge_product_0").performScrollTo().assertTextContains("szpinak")
        assertEquals("szpinak", prefs.getString(FRIDGE_CONTENTS_KEY, null))
    }

    private fun recipe(id: Long, title: String, ingredients: String) =
        RecipeEntity(id, title, "", ingredients, "Ugotuj", 100, 8, 10, 4, "Obiad")
}
