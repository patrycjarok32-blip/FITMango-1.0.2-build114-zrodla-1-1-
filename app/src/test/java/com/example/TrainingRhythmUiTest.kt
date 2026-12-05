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

    @Test fun pathShowsAllSixWeeksAndNamesTheMobilityIconOnCompactScreen() {
        val today = LocalDate.parse("2026-01-02")
        val weeks = TrainingRhythmSupport.weeks(today, listOf(
            CompletedSportFact(today, CompletedSportKind.MOBILITY, minutes = null, distanceKm = null)
        ))
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) { TrainingRhythmTimeline(weeks, today) }
                }
            }
        }
        compose.onNodeWithTag("training_rhythm_path").assertExists()
        compose.onAllNodesWithText("Brak zapisanych sesji").assertCountEquals(5)
        compose.onNodeWithTag("training_rhythm_current_week").performScrollTo().assertTextContains("w toku", substring = true)
        compose.onNodeWithText("Mobilność: 1").performScrollTo().assertIsDisplayed()
    }
}
