package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.WorkoutModeCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class WorkoutSessionAdjustmentsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun canReorderShortenAndConfirmSkipFromWorkoutPlayerWithoutChangingFuturePlan() {
        val day = "2026-12-26"
        val plan = SportPlan(day, "LEGS", false, listOf(PlannedExercise("Goblet squat", 1, 10),
            PlannedExercise("Glute bridge", 2, 10), PlannedExercise("Zakroki", 2, 10)), sessionId = "plan")
        val original = SportsData(plans = listOf(plan))
        val done = WorkoutEntry("Goblet squat", 1, 10, 15.0, true)
        var session by mutableStateOf(WorkoutSession("active", day, "LEGS", System.currentTimeMillis(), listOf(
            done, WorkoutEntry("Glute bridge", 1, 10, 10.0, false), WorkoutEntry("Glute bridge", 2, 10, 10.0, false),
            WorkoutEntry("Zakroki", 1, 10, 8.0, false), WorkoutEntry("Zakroki", 2, 10, 8.0, false),
        ), plannedSessionId = plan.sessionId))
        var data by mutableStateOf(original)
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(session), data, false,
                            onStart = {}, onEntry = { _, _, _, _, _, _ -> },
                            onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {},
                            onReplaceExercise = { _, _, _ -> },
                            onAdjustSession = { _, name, edit, committed ->
                                session = WorkoutSessionAdjustments.apply(session, name, edit)
                                committed()
                            })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_adjust_session").performScrollTo().performClick()
        compose.onNodeWithTag("workout_adjustment_list").performScrollToNode(hasTestTag("workout_adjust_MOVE_EARLIER_1"))
        compose.onNodeWithTag("workout_adjust_MOVE_EARLIER_1").performClick()
        compose.runOnIdle {
            assertEquals(listOf("Goblet squat", "Zakroki", "Glute bridge"),
                session.entries.map { it.exercise }.distinct())
        }
        compose.onNodeWithTag("workout_adjustment_list").performScrollToNode(hasTestTag("workout_adjust_REMOVE_LAST_PENDING_0"))
        compose.onNodeWithTag("workout_adjust_REMOVE_LAST_PENDING_0").performClick()
        compose.runOnIdle { assertEquals(1, session.entries.count { it.exercise == "Zakroki" }) }
        compose.onNodeWithTag("workout_adjustment_list").performScrollToNode(hasTestTag("workout_adjust_SKIP_PENDING_1"))
        compose.onNodeWithTag("workout_adjust_SKIP_PENDING_1").performClick()
        compose.onNodeWithText("Anuluj").performClick()
        compose.runOnIdle { assertEquals(2, session.entries.count { it.exercise == "Glute bridge" }) }
        compose.onNodeWithTag("workout_adjustment_list").performScrollToNode(hasTestTag("workout_adjust_SKIP_PENDING_1"))
        compose.onNodeWithTag("workout_adjust_SKIP_PENDING_1").performClick()
        compose.onNodeWithTag("workout_confirm_skip").performClick()
        compose.onNodeWithText("Gotowe").performClick()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 1 z 2 serii")
        compose.runOnIdle {
            assertEquals(done, session.entries.single { it.done })
            assertEquals(plan.sessionId, session.plannedSessionId)
            assertEquals(original, data)
        }
    }
}
