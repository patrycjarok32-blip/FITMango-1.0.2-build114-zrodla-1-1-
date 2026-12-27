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
class AvailableStrengthLoadsUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun activeWorkoutSavesAvailableLoadsAndUpdatesSuggestionWithoutChangingAnySet() {
        val day = "2026-12-26"
        val plan = SportPlan(day, "PULL", false, listOf(PlannedExercise("Wiosło", 2, 10)), sessionId = "plan")
        val current = WorkoutSession("now", day, "PULL", 300, (1..2).map { WorkoutEntry("Wiosło", it, 10, 20.0, false) },
            plannedSessionId = "plan")
        val history = listOf(1, 2).map { n -> WorkoutSession("past$n", "2026-12-1$n", "PULL", n * 50L,
            (1..2).map { WorkoutEntry("Wiosło", it, 11, 20.0, true, rir = 3) }, ended = n * 50L + 10, effort = 5) }
        val original = SportsData(plans = listOf(plan))
        var sports by mutableStateOf(original)
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(current) + history, sports, false,
                            onStart = {}, onEntry = { _, _, _, _, _, _ -> error("Should not change a set") },
                            onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> },
                            onSaveExerciseLoads = { exercise, weights, done ->
                                sports = AvailableStrengthLoads.update(sports, exercise, weights)
                                done()
                            })
                    }
                }
            }
        }
        compose.onNodeWithTag("strength_load_coach_quick").assertTextContains("21 kg", substring = true)
        compose.onNodeWithTag("strength_available_loads_open").performScrollTo().performClick()
        compose.onNodeWithTag("strength_available_loads_input").performScrollTo().performTextInput("20; 20,5; 21; 25")
        compose.onNodeWithTag("strength_available_loads_save").performScrollTo().assertIsEnabled().performClick()
        compose.onNodeWithTag("strength_load_coach_quick").assertTextContains("20,5 kg", substring = true)
        compose.runOnIdle {
            assertEquals(listOf(20.0, 20.5, 21.0, 25.0), sports.availableExerciseLoads["wiosło"])
            assertEquals(original, sports.copy(availableExerciseLoads = emptyMap()))
            assertTrue(current.entries.none { it.done })
        }
    }

    @Test fun activeWorkoutUsesObservedRecoveryWithoutChangingAnySet() {
        val today = java.time.LocalDate.now()
        val day = today.toString()
        val plan = SportPlan(day, "PULL", false, listOf(PlannedExercise("Wiosło", 2, 10)), sessionId = "plan")
        val current = WorkoutSession("now", day, "PULL", 300, (1..2).map { WorkoutEntry("Wiosło", it, 10, 20.0, false) },
            plannedSessionId = "plan")
        val history = listOf(1, 2).map { n -> WorkoutSession("past$n", today.minusDays((3-n).toLong()).toString(), "PULL", n * 50L,
            (1..2).map { WorkoutEntry("Wiosło", it, 11, 20.0, true, rir = 3) }, ended = n * 50L + 10, effort = 5) }
        val sports = SportsData(plans = listOf(plan), daily = listOf(ActivityDay(day, sleepMinutes = 300L)))
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(current) + history, sports, false,
                            onStart = {}, onEntry = { _, _, _, _, _, _ -> error("Should not change a set") },
                            onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> })
                    }
                }
            }
        }
        compose.onNodeWithTag("strength_load_coach_quick").assertTextContains("Dziś bez podwyżki", substring = true)
        compose.onNodeWithTag("strength_load_coach_open").performScrollTo().performClick()
        compose.onNodeWithText("Krótki sen:", substring = true).assertExists()
        compose.runOnIdle {
            assertTrue(current.entries.none { it.done })
            assertEquals(listOf(plan), sports.plans)
        }
    }
}
