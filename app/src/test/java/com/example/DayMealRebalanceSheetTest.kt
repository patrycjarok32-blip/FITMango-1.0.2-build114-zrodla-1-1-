package com.example

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.components.DayMealRebalanceSheet
import com.example.ui.components.DayMealRebalanceUiMeal
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DayMealRebalance
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w400dp-h1000dp")
class DayMealRebalanceSheetTest {
    @get:Rule val compose = createComposeRule()

    @Test fun requiresSelectionAndAnExplicitSaveAfterShowingBeforeAndAfter() {
        val mealBefore = DayMealRebalance.Nutrition(500.0, 30.0, 50.0, 20.0)
        val mealAfter = DayMealRebalance.Nutrition(400.0, 24.0, 40.0, 16.0)
        val dayBefore = DayMealRebalance.Nutrition(1800.0, 120.0, 180.0, 65.0)
        val dayAfter = DayMealRebalance.Nutrition(1700.0, 114.0, 170.0, 61.0)
        val meal = DayMealRebalanceUiMeal(12, "Obiad", "Potrawa testowa", 1f, mealBefore)
        val selected = mutableStateOf<Set<Long>>(emptySet())
        val preview = mutableStateOf<DayMealRebalance.Preview?>(null)
        var saves = 0
        compose.setContent {
            MojaDietaAiTheme {
                DayMealRebalanceSheet(
                    meals = listOf(meal),
                    before = dayBefore,
                    goal = DayMealRebalance.Nutrition(1700.0),
                    preview = preview.value,
                    selectedIds = selected.value,
                    onSelectionChange = { selected.value = it; preview.value = null },
                    onPreview = {
                        preview.value = DayMealRebalance.Preview(dayBefore, dayAfter,
                            listOf(DayMealRebalance.Change(meal.id, 1f, .8f, mealBefore, mealAfter)))
                    },
                    onSave = { saves++ },
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithTag("day_rebalance_save").assertDoesNotExist()
        compose.onNodeWithTag("day_rebalance_preview").assertIsNotEnabled()
        compose.onNodeWithTag("day_rebalance_select_12").performScrollTo().performClick().assertIsOn()
        compose.onNodeWithTag("day_rebalance_preview").assertIsEnabled().performClick()
        compose.onNodeWithText("1800 → 1700 kcal").assertExists()
        compose.onNodeWithText("Białko: 120 → 114 g").assertExists()
        compose.runOnIdle { assertEquals(0, saves) }
        compose.onNodeWithTag("day_rebalance_save").performClick()
        compose.runOnIdle { assertEquals(1, saves) }
    }
}
