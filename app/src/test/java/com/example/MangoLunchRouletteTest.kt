package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.RecipeEntity
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.MangoLunchRouletteDialog
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MangoLunchRoulette
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MangoLunchRouletteTest {
    @get:Rule val compose = createComposeRule()

    private fun recipe(id: Long, name: String, category: String = "Obiad") =
        RecipeEntity(id = id, title = name, description = "", ingredients = "", instructions = "",
            calories = 0, protein = 0, carbs = 0, fat = 0, category = category)

    @Test fun fastPoolUsesKnownTimesAndRerollAvoidsPreviousWhenPossible() {
        val quick = recipe(1, "Zupa")
        val unknown = recipe(2, "Makaron")
        val slow = recipe(3, "Pieczeń")
        val snack = recipe(4, "Jabłko", "Przekąska")
        val times = mapOf(1L to 20, 3L to 21, 4L to 5)
        val library = listOf(quick, unknown, slow, snack, quick)
        assertEquals(listOf(quick), MangoLunchRoulette.eligible(library, false, true) { times[it.id] })
        assertEquals(listOf(quick, unknown, slow), MangoLunchRoulette.eligible(library, false, false) { times[it.id] })
        assertEquals(unknown, MangoLunchRoulette.draw(listOf(quick, unknown), quick.id))
        assertNull(MangoLunchRoulette.draw(emptyList(), null))
    }

    @Test fun unknownRecipesAreExcludedOnlyWhileTimeFilterIsActiveAndAddIsExplicit() {
        val unknown = recipe(8, "Ryż z warzywami")
        var add: RecipeEntity? = null
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    MangoLunchRouletteDialog(listOf(unknown), { null }, {}, {}, { add = it })
                }
            }
        }
        compose.onNodeWithTag("mango_lunch_fast").performClick()
        compose.onNodeWithTag("mango_lunch_draw").assertIsNotEnabled()
        compose.onNodeWithTag("mango_lunch_remove_time").performScrollTo().performClick()
        compose.onNodeWithTag("mango_lunch_draw").performClick()
        compose.onNodeWithTag("mango_lunch_result").assertTextEquals(unknown.title)
        compose.onNodeWithText("Czas niepodany").assertExists()
        compose.runOnIdle { assertNull(add) }
        compose.onNodeWithTag("mango_lunch_add").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(unknown, add) }
    }
}
