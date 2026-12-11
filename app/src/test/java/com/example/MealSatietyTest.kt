package com.example

import android.content.Context
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.MealPlanEntity
import com.example.data.RecipeEntity
import com.example.data.RecipeIngredientEntity
import com.example.ui.components.MealSatietyDialog
import com.example.ui.components.MealSatietyEstimateLine
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MealSatietyEstimate
import com.example.viewmodel.MealPlannerSupport
import com.example.viewmodel.ScaledMealNutrition
import com.example.viewmodel.estimateMealSatiety
import com.example.viewmodel.MealSatietyJournal
import com.example.viewmodel.MealSatietyNote
import com.example.viewmodel.MealSatietySupport
import com.example.viewmodel.SatietyBand
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MealSatietyTest {
    @get:Rule val compose = createComposeRule()
    private val day = "2026-12-07"
    private val meal = MealPlanEntity(1, day, "Obiad", 9, "Zupa", 1f, 320, true, day)
    private val recipe = RecipeEntity(9, "Zupa", "", "Soczewica", "", 320, 25, 40, 5, "Lunch")
    private val ingredient = RecipeIngredientEntity(id = 1, recipeId = 9, foodName = "Soczewica")

    @Test fun onlyMatchingRecipePortionsWithoutOverridesAreComparable() {
        val first = MealSatietySupport.comparable(meal, recipe, listOf(ingredient))
        assertNotNull(first)
        assertEquals(first, MealSatietySupport.comparable(meal.copy(id = 2), recipe, listOf(ingredient.copy(id = 100))))
        assertNotEquals(first, MealSatietySupport.comparable(meal.copy(servings = 0.5f), recipe, listOf(ingredient)))
        assertNotEquals(first, MealSatietySupport.comparable(meal, recipe, listOf(ingredient.copy(quantity = 120f))))
        assertNull(MealSatietySupport.comparable(meal, recipe, listOf(ingredient, ingredient.copy(recipeId = -1))))
        assertNull(MealSatietySupport.occurrence(meal.copy(isCompleted = false)))
        assertNotEquals(MealSatietySupport.occurrence(meal), MealSatietySupport.occurrence(meal.copy(servings = 0.5f)))
    }

    @Test fun typicalRequiresThreeMatchingAndStillEatenObservations() {
        val common = SatietyBand.TWO_TO_THREE
        val notes = listOf(
            MealSatietyNote("a", "base", common),
            MealSatietyNote("b", "base", common),
            MealSatietyNote("c", "base", SatietyBand.THREE_TO_FOUR),
            MealSatietyNote("d", "other", SatietyBand.FOUR_PLUS),
        )
        val fewer = MealSatietySupport.summarize(notes, "base", setOf("a", "b", "d"))
        assertEquals(2, fewer.count)
        assertNull(fewer.typical)
        assertEquals(common, fewer.last)
        assertEquals(common, MealSatietySupport.summarize(notes, "base", setOf("a", "b", "c", "d")).typical)
        val spread = notes.map { if (it.occurrence == "c") it.copy(band = SatietyBand.UNDER_ONE) else it }
        assertNull(MealSatietySupport.summarize(spread, "base", setOf("a", "b", "c", "d")).typical)
    }

    @Test fun localJournalReopensAndEditsOrRemovesOneNote() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val first = MealSatietyJournal(context)
        val id = requireNotNull(MealSatietySupport.occurrence(meal))
        first.record(id, "base", SatietyBand.ONE_TO_TWO)
        first.record(id, "base", SatietyBand.TWO_TO_THREE)
        val reopened = MealSatietyJournal(context)
        assertEquals(listOf(MealSatietyNote(id, "base", SatietyBand.TWO_TO_THREE)), reopened.read())
        reopened.record(id, null, null)
        assertTrue(first.read().isEmpty())
    }

    @Test fun choosingBandRequiresExplicitSave() {
        var result: SatietyBand? = null
        compose.setContent {
            MojaDietaAiTheme {
                MealSatietyDialog("Zupa", null, false, null, {}, { result = it })
            }
        }
        compose.onNodeWithTag("satiety_save").assertIsNotEnabled()
        compose.onNodeWithTag("satiety_band_TWO_TO_THREE").performClick()
        compose.runOnIdle { assertNull(result) }
        compose.onNodeWithTag("satiety_save").performClick()
        compose.runOnIdle { assertEquals(SatietyBand.TWO_TO_THREE, result) }
    }

    @Test fun automaticEstimateUsesTheActualPortionAndDoesNotGuessMissingData() {
        val half = MealPlannerSupport.calculateScaledNutrition(meal.copy(servings = .5f), recipe)
        val one = MealPlannerSupport.calculateScaledNutrition(meal, recipe)
        val two = MealPlannerSupport.calculateScaledNutrition(meal.copy(servings = 2f), recipe)
        assertEquals(MealSatietyEstimate(60, 150, 160, 13), estimateMealSatiety(half))
        assertEquals(MealSatietyEstimate(90, 180, 320, 25), estimateMealSatiety(one))
        assertEquals(MealSatietyEstimate(180, 240, 640, 50), estimateMealSatiety(two))
        assertNull(estimateMealSatiety(one.copy(protein = null)))
        assertNull(estimateMealSatiety(one.copy(calories = null)))
        assertNull(estimateMealSatiety(one.copy(isPartial = true)))
        assertNull(estimateMealSatiety(one.copy(protein = 100)))
    }

    @Test fun commonMealsPreviouslyCollapsedIntoSameBandNowDiffer() {
        fun estimate(calories: Int, protein: Int) =
            requireNotNull(estimateMealSatiety(ScaledMealNutrition(calories, protein, 40, 10)))
        val examples = listOf(estimate(240, 7), estimate(320, 20), estimate(405, 30), estimate(650, 16))
        assertEquals(listOf(60, 90, 120, 150), examples.map { it.minimumMinutes })
        assertTrue(examples.zipWithNext().all { (left, right) -> left.maximumMinutes > right.minimumMinutes })
        val sameCaloriesLessProtein = estimate(320, 5)
        val sameCaloriesMoreProtein = estimate(320, 30)
        assertTrue(sameCaloriesLessProtein.minimumMinutes < sameCaloriesMoreProtein.minimumMinutes)
    }

    @Test fun automaticTimeShowsWithoutAnyPriorObservations() {
        compose.setContent {
            MojaDietaAiTheme {
                MealSatietyEstimateLine(estimateMealSatiety(ScaledMealNutrition(480, 25, 52, 16)))
            }
        }
        compose.onNodeWithText("Szacowana sytość: 2 godz. – 3 godz. 30 min").assertExists()
        compose.onNodeWithText("Dla tej porcji: 480 kcal · 25 g białka.").assertExists()
        compose.onNodeWithText("Od końca posiłku.", substring = true).assertExists()
    }

}
