package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.SportTodayDashboard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class SportTodayUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun primaryTargetsTheActualNextSessionAndAllSessionsRemainSelectable() {
        val today = LocalDate.parse("2026-12-04")
        val pull = SportPlan(today.toString(), "PULL", false,
            listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "pull")
        val run = SportPlan(today.toString(), "Long Run", false, category = "Cardio", sessionId = "run")
        val mobility = SportPlan(today.toString(), "Stretching", false,
            category = "Mobilność i stretching", sessionId = "stretch")
        var primary: Pair<SportPlan, String>? = null
        var opened: String? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportTodayDashboard(today, SportsData(plans = listOf(pull, run, mobility)), emptyList(),
                        null, {}, {}, {}, {}, onPrimaryPlan = { plan, key -> primary = plan to key },
                        onOpenSession = { opened = it })
                }
            }
        }
        compose.onAllNodesWithTag("sport5_start").assertCountEquals(1)
        listOf("STRENGTH", "RUN", "MOBILITY").forEach { glyph ->
            compose.onNodeWithTag("sport_day_glyph_$glyph", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("sport_today_completion").assertExists()
        compose.onNodeWithText("Rozpocznij trening").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(pull to "pull", primary) }
        listOf("pull", "run", "stretch").forEach { compose.onNodeWithTag("sport_today_session_$it").assertExists() }
        compose.onAllNodesWithText("Zaplanowano", useUnmergedTree = true).assertCountEquals(3)
        compose.onNodeWithTag("sport_today_session_stretch").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("stretch", opened) }
    }

    @Test fun plannedRestShowsLeafInsteadOfEmptyCompletion() {
        val today = LocalDate.parse("2026-12-04")
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportTodayDashboard(today, SportsData(plans = listOf(SportPlan(today.toString(), "Odpoczynek", true))),
                        emptyList(), null, {}, {}, {}, {})
                }
            }
        }
        compose.onNodeWithTag("sport_rest_day_art").assertExists()
        compose.onNodeWithText("Dziś regeneracja").assertExists()
        compose.onNodeWithTag("sport_today_completion").assertDoesNotExist()
        compose.onNodeWithText("Sesje z planu: 0 / 0").assertDoesNotExist()
        compose.onNodeWithText("Zobacz plan").assertExists()
    }
}
