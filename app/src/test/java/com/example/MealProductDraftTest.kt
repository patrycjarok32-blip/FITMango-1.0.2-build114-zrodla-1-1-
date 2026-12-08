package com.example

import android.app.Application
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.viewModelScope
import androidx.test.core.app.ApplicationProvider
import com.example.data.MealPlanEntity
import com.example.ui.components.MealProductAdditionDialog
import com.example.ui.components.ResumeMealDraftCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DietaViewModel
import com.example.viewmodel.MealDraftDestination
import com.example.viewmodel.MealProductDraftStore
import com.example.viewmodel.MealProductEditorState
import com.example.viewmodel.SubstituteCandidate
import com.example.viewmodel.SubstituteOptionMode
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MealProductDraftTest {
    @get:Rule val compose = createComposeRule()
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val target = MealDraftDestination.slot("2026-12-09", "Obiad")
    private val query = hasTestTag("off_search_input")
    private val resume = hasTestTag("resume_meal_product_draft")

    @Before fun clearDraftPrefs() {
        assertTrue(app.getSharedPreferences("FITMangoMealProductDrafts", Context.MODE_PRIVATE).edit().clear().commit())
    }

    @Test fun resumesTypedProductAtTheExactSlotFromDashboardAfterLeavingEditor() {
        val vm = DietaViewModel(app)
        val inPlanner = mutableStateOf(true)
        val store = MealProductDraftStore(app)
        try {
            compose.setContent {
                MojaDietaAiTheme {
                    if (inPlanner.value) MealProductAdditionDialog(
                        viewModel = vm,
                        mealTitle = target.title,
                        onDismiss = { inPlanner.value = false },
                        draftDestination = target,
                        onSave = { _, _, _, _ -> fail("No product should be saved from this draft.") },
                    ) else ResumeMealDraftCard(vm)
                }
            }
            compose.onNode(query).performTextInput("Mleko")
            compose.onNodeWithTag("cancel_swap_button").performClick()
            assertEquals("Mleko", store.read(target)?.query)
            waitForCount(resume, 1)
            compose.onNode(resume).assert(hasText("Mleko · Obiad", substring = true)).performClick()
            compose.onNode(query).assertTextContains("Mleko")
            compose.onNodeWithTag("discard_meal_product_draft").performClick()
            waitForCount(resume, 0)
            assertNull(store.read(target))
        } finally {
            vm.viewModelScope.cancel()
        }
    }

    @Test fun keepsSelectionAndExactAmountSeparateBetweenMealAndSlot() {
        val store = MealProductDraftStore(app)
        val meal = MealPlanEntity(
            id = 8, dayOfWeek = target.day, mealType = target.category, recipeId = 77,
            recipeTitle = "Owsianka", calories = 300,
        )
        val destination = MealDraftDestination.meal(meal)
        val selected = SubstituteCandidate(
            name = "Mleko", brand = "Test", imageUrl = "https://example.org/photo", caloriesPer100g = 45f,
            defaultUnit = "ml", source = SubstituteOptionMode.BARCODE_SCAN,
        )
        val editor = MealProductEditorState(
            candidate = selected, unit = "ml", quantity = "125,5",
            barcode = "12345678", mode = SubstituteOptionMode.BARCODE_SCAN, showMoreSources = true,
        )
        store.update(target, MealProductEditorState(query = "Jabłko"))
        store.update(destination, editor)
        val reopened = MealProductDraftStore(app)
        assertEquals(editor, reopened.read(destination))
        assertEquals("Jabłko", reopened.read(target)?.query)
        assertEquals(meal, destination.findMeal(listOf(meal)))
        assertNull(destination.findMeal(listOf(meal.copy(recipeId = 12))))
        assertNull(destination.findMeal(listOf(meal.copy(dayOfWeek = "2026-12-10"))))
        store.remove(destination)
        assertNull(reopened.read(destination))
        assertNotNull(reopened.read(target))
    }

    @Test fun openingAnEmptyEditorDoesNotCreateADraft() {
        val store = MealProductDraftStore(app)
        store.update(target, MealProductEditorState(showMoreSources = true))
        assertTrue(store.readAll().isEmpty())
    }

    private fun waitForCount(matcher: SemanticsMatcher, count: Int) {
        compose.waitUntil(timeoutMillis = 5_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodes(matcher).fetchSemanticsNodes().size == count
        }
    }
}
