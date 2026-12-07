package com.example

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.screens.WeightTrendChart
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.WeightChartCursorSupport
import com.example.viewmodel.WeightPoint
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class WeightChartCursorTest {
    @get:Rule val compose = createComposeRule()

    @Test fun cursorUsesRealDaysInsteadOfEqualIndexSpacing() {
        val samples = listOf(10L, 11L, 30L)
        assertEquals(1, WeightChartCursorSupport.nearest(samples, 0.25f))
        assertEquals(2, WeightChartCursorSupport.nearest(samples, 1.2f))
        assertEquals(0, WeightChartCursorSupport.nearest(samples, -0.1f))
    }

    @Test fun dragAndAccessibleButtonsMoveBetweenActualMeasurementsWithReducedMotion() {
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    WeightTrendChart(listOf(
                        WeightPoint("2026-11-30", 62.5),
                        WeightPoint("2026-12-01", 61.5),
                        WeightPoint("2026-12-06", 60.5),
                    ))
                }
            }
        }
        compose.onNodeWithTag("effects_weight_chart").performTouchInput {
            swipe(Offset(width * 0.05f, centerY), Offset(width * 0.95f, centerY), 300L)
        }
        compose.onNodeWithTag("effects_weight_cursor_label").assertTextContains("06.12.2026", substring = true)
        compose.onNodeWithTag("effects_weight_cursor_delta").assertExists()
        compose.onNodeWithText("‹ Poprzedni").performClick()
        compose.onNodeWithTag("effects_weight_cursor_label").assertTextContains("01.12.2026", substring = true)
    }
}
