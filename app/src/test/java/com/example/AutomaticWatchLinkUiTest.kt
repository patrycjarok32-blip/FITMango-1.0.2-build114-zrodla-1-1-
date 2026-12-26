package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.SportWatchActivities
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h850dp")
class AutomaticWatchLinkUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun automaticWatchAssociationCanBeUndoneFromActualWatchCard() {
        val day = LocalDate.of(2026, 11, 16)
        val start = day.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        val end = start.plusSeconds(1800)
        val watch = SportSession("watch", "Siłowy", start.toString(), end.toString(), "Health Connect",
            activityType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)
        val workout = WorkoutSession("saved", day.toString(), "LEGS", start.toEpochMilli(),
            listOf(WorkoutEntry("Przysiad", 1, 10, 15.0, true)), end.toEpochMilli())
        val workouts = listOf(workout)
        val linked = PlannedActivityMatching.autoLinkSavedWorkouts(SportsData(history = listOf(watch)), workouts, end.plusSeconds(60))
        val state = mutableStateOf(linked)
        assertEquals(watch.id, linked.linkedWorkouts[workout.id])
        compose.setContent { MojaDietaAiTheme {
            CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportWatchActivities(listOf(watch), state.value, workouts, false,
                        onUnlink = { state.value = PlannedActivityMatching.unlink(it, state.value) }) { _, _ -> }
                }
            }
        } }
        compose.onNodeWithTag("sport_watch_auto_link_watch").performScrollTo().assertExists()
        compose.onNodeWithTag("sport_watch_undo_watch").performScrollTo().performClick()
        compose.onNodeWithTag("sport_watch_auto_link_watch").assertDoesNotExist()
        compose.onNodeWithTag("sport_watch_link_watch").assertExists()
        compose.runOnIdle {
            assertTrue(state.value.linkedWorkouts.isEmpty())
            assertEquals(listOf(watch), state.value.history)
            assertTrue(PlannedActivityMatching.autoLinkSavedWorkouts(state.value, workouts, end.plusSeconds(60)).linkedWorkouts.isEmpty())
        }
    }
}
