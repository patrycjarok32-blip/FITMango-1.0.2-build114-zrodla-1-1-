package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.TrainingRhythmTimeline
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class TrainingRhythmUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun pathShowsCurrentWeekFirstAndExpandsAndCollapsesHistoryAndDetails() {
        val today = LocalDate.parse("2026-01-02")
        val previous = today.minusWeeks(1)
        val weeks = TrainingRhythmSupport.weeks(today, listOf(
            CompletedSportFact(today, CompletedSportKind.MOBILITY, minutes = 20, distanceKm = null, title = "Joga"),
            CompletedSportFact(previous, CompletedSportKind.STRENGTH, minutes = 40, distanceKm = null, title = "PULL — dom")
        ))
        val currentStart = weeks.first().from.toString()
        val previousStart = weeks[1].from.toString()
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { TrainingRhythmTimeline(weeks, today) }
                }
            }
        }
        compose.onNodeWithTag("training_rhythm_path").assertExists()
        compose.onNodeWithTag("training_rhythm_week_$previousStart").assertDoesNotExist()
        compose.onNodeWithTag("training_rhythm_summary_$currentStart").assertTextContains("Sesje: 1", substring = true)
        compose.onNodeWithText("Mobilność: 1").performScrollTo().assertIsDisplayed()
        compose.onNodeWithTag("training_rhythm_open_$currentStart").performClick()
        compose.onNodeWithTag("training_rhythm_details_$currentStart").assertExists()
        compose.onNodeWithText("Mobilność · Joga").assertExists()
        compose.onNodeWithTag("training_rhythm_toggle_history").performScrollTo().performClick()
        compose.onNodeWithTag("training_rhythm_week_$previousStart").assertExists()
        compose.onAllNodesWithText("Brak zapisanych sesji").assertCountEquals(4)
        val newest = compose.onNodeWithTag("training_rhythm_week_$currentStart").fetchSemanticsNode().boundsInRoot.top
        val older = compose.onNodeWithTag("training_rhythm_week_$previousStart").fetchSemanticsNode().boundsInRoot.top
        org.junit.Assert.assertTrue(newest <= older)
        compose.onNodeWithTag("training_rhythm_open_$previousStart").performScrollTo().performClick()
        compose.onNodeWithTag("training_rhythm_details_$previousStart").assertExists()
        compose.onNodeWithTag("training_rhythm_details_$currentStart").assertDoesNotExist()
        compose.onNodeWithText("Siła · PULL — dom").assertExists()
        compose.onNodeWithTag("training_rhythm_toggle_history").performScrollTo().performClick()
        compose.onNodeWithTag("training_rhythm_week_$previousStart").assertDoesNotExist()
        compose.onNodeWithTag("training_rhythm_details_$previousStart").assertDoesNotExist()
    }
}
