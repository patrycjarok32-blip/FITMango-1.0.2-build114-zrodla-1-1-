package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.WeightLogEntity
import com.example.ui.components.PlateauComparisonCard
import com.example.ui.components.WeeklySummaryCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [36], qualifiers = "w390dp-h850dp")
class PlateauComparisonUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun balanceSectionShowsBeforeAfterAndKeepsUnknownFoodAndEnergyExplicit() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val vm = DietaViewModel(app)
        val start = LocalDate.parse("2026-10-05")
        val today = start.plusDays(55)
        val weights = (0..55).filter { it % 7 == 2 || it % 7 == 5 }.map {
            WeightLogEntity(date = start.plusDays(it.toLong()).toString(), weightKg = (78.6 - minOf(it, 28) * .06).toFloat())
        }
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WeeklySummaryCard(vm, detailed = true) {
                        PlateauComparisonCard(vm, today, weights, emptyList(), emptyList(), emptyList(), SportsData(), emptyList())
                    }
                }
            }
        }
        compose.onNodeWithTag("section_weekly_energy_details").performClick()
        compose.waitUntil(6_000L) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("plateau_trend_status").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("plateau_trend_status").assertTextContains("stabilniejszy trend", substring = true)
        compose.onNodeWithTag("plateau_expand").performScrollTo().performClick()
        compose.onNodeWithText("Przed •", substring = true).assertExists()
        compose.onNodeWithText("Po •", substring = true).assertExists()
        compose.onNodeWithText("Dni bez zapisanego sprawdzenia w FITMango", substring = true).assertExists()
        compose.onNodeWithText("Nie wyciągaj wniosku", substring = true).assertExists()
    }
}
