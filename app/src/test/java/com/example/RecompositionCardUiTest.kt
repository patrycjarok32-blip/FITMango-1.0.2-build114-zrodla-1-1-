package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.UserProfileEntity
import com.example.ui.components.RecompositionCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class RecompositionCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun emptyHistoryDoesNotShowZeroAndOpensExistingProfileControls() {
        var profileOpened = false
        val today = LocalDate.parse("2027-01-03")
        val report = RecompositionSupport.build(today, 30, today.toString(), emptyList(), emptyList(),
            emptyList(), emptyList(), SportsData(), EffectsSettings())
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RecompositionCard(report, UserProfileEntity(goal = "Rekompozycja", targetProtein = 114),
                        { profileOpened = true }, {}, {})
                }
            }
        }
        compose.onNodeWithTag("recomposition_report").assertExists()
        compose.onNodeWithText("Centrum rekompozycji").assertExists()
        compose.onNodeWithText("Brakuje porównania: talii, średnich wagi, siły.").assertExists()
        compose.onNodeWithText("Talia: Brak danych").assertExists()
        compose.onNodeWithText("Białko: brak danych / 114 g (aktualny cel)").assertExists()
        compose.onNodeWithText("Cele i makro").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(profileOpened) }
    }
    @Test fun centerShowsCrossSignalOverviewAndFiveIndicatorsBeforeDetails() {
        val today = LocalDate.parse("2027-01-30")
        val start = today.minusDays(29)
        val report = RecompositionReport(start, today, 61.0, 61.0, 6,
            ReductionMetric(65.0, 64.0, 3), ReductionMetric(92.0, 92.0, 2),
            listOf(GoalLift("Przysiad", 8, GoalChange(GoalMeasure(start, 10.0), GoalMeasure(today, 12.0)))),
            5, 1, 1900.0, 110.0, 7.0, 4, 1, 3.0, 2.0, 3, 2)
        var measurementsOpened = false
        var sportOpened = false
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    RecompositionCard(report, UserProfileEntity(goal = "Rekompozycja", targetProtein = 114),
                        {}, { measurementsOpened = true }, { sportOpened = true })
                }
            }
        }
        compose.onNodeWithText("Przy podobnej średniej wagi talia jest mniejsza", substring = true).assertExists()
        listOf("recomposition_circumferences", "recomposition_weight", "recomposition_strength",
            "recomposition_protein", "recomposition_recovery").forEach { compose.onNodeWithTag(it).assertExists() }
        compose.onNodeWithText("Zatwierdzone dni: 5 · w tym niepełne/szacunkowe: 1").assertDoesNotExist()
        compose.onNodeWithTag("recomposition_focus").assertExists()
        compose.onNodeWithText("Przysiad · 8 powt.", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("recomposition_details").performScrollTo().performClick()
        compose.onNodeWithText("Przysiad · 8 powt.", substring = true).assertExists()
        compose.onNodeWithText("Kalorie:", substring = true).assertExists()
        compose.onNodeWithText("Zatwierdzone dni: 5 · w tym niepełne/szacunkowe: 1").assertExists()
        compose.onNodeWithTag("recomposition_details").performScrollTo().performClick()
        compose.onNodeWithText("Przysiad · 8 powt.", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Pomiary").performScrollTo().performClick()
        compose.onNodeWithText("Siła").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(measurementsOpened); assertTrue(sportOpened) }
    }

}
