package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.WorkoutSmallSuccessCard
import com.example.ui.components.StrengthWeeklyReview
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.SportsData
import com.example.viewmodel.SportSet
import java.time.LocalDate
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class WorkoutCompletionCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun existingSavedWorkoutCardShowsSummaryEvenWithoutPersonalRecord() {
        val session = WorkoutSession("done", "2026-12-26", "PULL", 1000L,
            listOf(WorkoutEntry("Wiosłowanie", 1, 8, 20.0, true),
                WorkoutEntry("Pompki", 1, 10, 0.0, true),
                WorkoutEntry("Przysiad", 1, 8, 20.0, false)),
            ended = 121000L, pausedMillis = 30000L)
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutSmallSuccessCard(session, listOf(session), SportsData(), play = false, onPlayed = {})
                    }
                }
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("workout_summary_duration").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Podsumowanie treningu").assertExists()
        compose.onNodeWithTag("workout_summary_duration").assertTextEquals("Czas aktywny: 1 min 30 s")
        compose.onNodeWithTag("workout_summary_sets").assertTextEquals("Ukończone serie: 2/3 • powtórzenia: 18")
        compose.onNodeWithTag("workout_summary_volume").assertDoesNotExist()
        compose.onNodeWithTag("workout_summary_details").performScrollTo().performClick()
        compose.onNodeWithTag("workout_summary_volume").assertTextEquals("Objętość zewnętrzna: 160 kg (ciężar × powt.)")
        compose.onNodeWithTag("workout_summary_records").assertTextEquals("Brak wcześniejszych porównywalnych serii z ciężarem.")
    }
    @Test fun compactSummaryShowsComparableLoadAndOneConservativeNextStepBeforeDetails() {
        val exercise = "Wiosłowanie"
        val earlier = WorkoutSession("old", "2026-12-23", "PULL", 1000L,
            listOf(WorkoutEntry(exercise, 1, 9, 20.0, true, rir = 2)), ended = 2010L, effort = 5)
        val saved = earlier.copy(id = "now", date = "2026-12-26", started = 3000L, ended = 4010L,
            plannedSessionId = "plan")
        val data = SportsData(plans = listOf(com.example.viewmodel.SportPlan(saved.date, saved.title, false,
            listOf(com.example.viewmodel.PlannedExercise(exercise, 1, 8)), sessionId = "plan")),
            availableExerciseLoads = mapOf("wiosłowanie" to listOf(20.0, 20.5, 25.0)))
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutSmallSuccessCard(saved, listOf(saved, earlier), data, play = false, onPlayed = {})
                    }
                }
            }
        }
        compose.waitUntil(5000) { compose.onAllNodesWithTag("workout_summary_next").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithTag("workout_summary_comparison").assertTextEquals(
            "Wiosłowanie • 9 powt.\nPoprzednio 20 kg (23.12.2026) → dziś 20 kg")
        compose.onNodeWithTag("workout_summary_next").assertTextEquals(
            "Wiosłowanie: Rozważ 20,5 kg przy dobrej technice i bez bólu.")
        compose.onNodeWithTag("workout_summary_volume").assertDoesNotExist()
        compose.onNodeWithTag("workout_summary_details").performScrollTo().performClick()
        compose.onNodeWithTag("workout_summary_volume").assertExists()
    }

    @Test fun weeklyReviewExpandsActualGroupSetsAndExternalLoad() {
        val today = LocalDate.parse("2026-12-26")
        val row = SportSet("row", "2026-12-22", "Wiosłowanie hantlami", 8, 20.0, 100L)
        val push = SportSet("push", "2026-12-26", "Pompki", 12, 0.0, 200L)
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    StrengthWeeklyReview(SportsData(sets = listOf(row, row, push)), today)
                }
            }
        }
        compose.onNodeWithTag("weekly_strength_group_summary").assertExists()
        compose.onNodeWithText("Pokaż szczegóły").performScrollTo().performClick()
        compose.onNodeWithTag("weekly_strength_group_BACK").assertTextEquals("Plecy: 1 seria • 160 kg")
        compose.onNodeWithTag("weekly_strength_group_CHEST").assertTextEquals("Klatka: 1 seria • brak zapisanego ciężaru")
    }
}
