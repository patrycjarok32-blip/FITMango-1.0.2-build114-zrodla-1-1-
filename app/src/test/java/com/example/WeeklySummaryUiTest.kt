package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsProperties
import com.example.ui.components.BeverageBreakdown
import com.example.viewmodel.BeverageBalance
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.WeeklyBalanceOverview
import com.example.ui.components.WeeklyBars
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.WeeklyBalanceCoverage
import com.example.viewmodel.WeeklyEnergyAnalysis
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class WeeklySummaryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun distinguishesDietApprovalFromBalanceAndSendsTappedDateToHistory() {
        val start = LocalDate.parse("2026-11-30")
        val dates = (0L..6L).map(start::plusDays)
        val balance = WeeklyEnergyAnalysis(listOf(dates[0], dates[1], dates[2]).map { it.toString() }, 4831, 4316.0)
        var openedDate: String? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column {
                    WeeklyBalanceOverview(WeeklyBalanceCoverage(7, 5, 1, balance), profileEnergy = false)
                    WeeklyBars(dates, List(7) { 200f }, List(7) { null }, true, null,
                        300f, "kcal", null) { openedDate = it }
                }
            }
        }
        compose.onNodeWithTag("weekly_food_coverage").assertTextEquals("Dni z zatwierdzonymi posiłkami: 5/7")
        compose.onNodeWithTag("weekly_energy_coverage").assertTextEquals("Dni uwzględnione w bilansie: 3/7")
        compose.onNodeWithTag("weekly_energy_balance").assertTextEquals("Nadwyżka: 515 kcal łącznie")
        compose.onNodeWithTag("weekly_day_2026-12-03").performClick()
        compose.runOnIdle { assertEquals("2026-12-03", openedDate) }
    }

    @Test fun drinkVesselsHaveTextLabelsAndChartAccessibilityDescriptions() {
        val start = LocalDate.parse("2026-12-01")
        val dates = (0L..6L).map(start::plusDays)
        val day = BeverageBalance(250, 150, 100)
        compose.setContent {
            MojaDietaAiTheme {
                Column {
                    BeverageBreakdown(day)
                    WeeklyBars(dates, List(7) { i -> if (i == 0) 500f else null }, List(7) { null },
                        false, null, 550f, "ml", null, drinks = List(7) { i -> if (i == 0) day else null }) {}
                }
            }
        }
        compose.onNodeWithTag("hydration_water_glass").assertExists()
        compose.onNodeWithTag("hydration_other_mug").assertExists()
        compose.onNodeWithText("Woda: 250 ml").assertExists()
        compose.onNodeWithText("Inne napoje: 150 ml").assertExists()
        compose.onNodeWithText("Bez kategorii: 100 ml").assertExists()
        val chart = compose.onNodeWithTag("weekly_summary_chart").fetchSemanticsNode()
        val label = chart.config[SemanticsProperties.ContentDescription].single()
        org.junit.Assert.assertTrue(label.contains("woda 250 ml, inne napoje 150 ml, bez kategorii 100 ml"))
    }
}
