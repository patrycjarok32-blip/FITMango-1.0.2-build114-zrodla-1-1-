package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.WorkoutModeCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class WorkoutRirUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun optionalRirIsSavedOnlyWithSetAndDoesNotCarryIntoNextSet() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val day = "2026-12-20"
        val plan = SportPlan(day, "PUSH", false, listOf(PlannedExercise("Floor press", 3, 8, 90)), sessionId = "push")
        var session by mutableStateOf(WorkoutSession("active", day, "PUSH", 300,
            (1..3).map { WorkoutEntry("Floor press", it, 8, 20.0, false) }, plannedSessionId = plan.sessionId))
        val past = WorkoutSession("past", "2026-12-15", "PUSH", 100L,
            listOf(WorkoutEntry("Floor press", 1, 9, 18.0, true, 3)), ended = 200L, effort = 5)
        WorkoutSessionStore.write(context, listOf(session))
        var writes = 0
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(session, past), SportsData(plans = listOf(plan)), busy = false,
                            onStart = {}, onEntry = { _, _, _, _, _, _ -> error("RIR path expected") },
                            onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {},
                            onReplaceExercise = { _, _, _ -> },
                            onEntryWithRir = { _, index, reps, kg, done, rir, onSaved ->
                                writes++
                                session = session.copy(entries = session.entries.mapIndexed { i, e ->
                                    if (i == index) e.copy(reps = reps, kg = kg, done = done, rir = rir) else e
                                })
                                WorkoutSessionStore.write(context, listOf(session))
                                onSaved()
                            })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_last_load").assertTextEquals("Ostatni ciężar: 18 kg × 9 powt.")
        compose.onNodeWithTag("workout_last_rir").assertTextEquals("Ostatni zapas: RIR 3")
        compose.onNodeWithTag("workout_rir_choice").performScrollTo()
            .assertTextEquals("Zapas powtórzeń (opcjonalnie): nie oceniono ▾").performClick()
        compose.onNodeWithTag("workout_rir_1").performClick()
        compose.onNodeWithTag("workout_rir_choice").assertTextEquals("Zapas powtórzeń (opcjonalnie): 1 ▾")
        compose.runOnIdle { check(writes == 0 && WorkoutSessionStore.read(context).single().entries.first().rir == null) }
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.onNodeWithTag("strength_load_coach_quick").assertTextEquals("Mango Trener: Mały zapas w tej sesji — nie zwiększaj ciężaru ani powtórzeń.")
        compose.onNodeWithTag("workout_rir_choice").performScrollTo()
            .assertTextEquals("Zapas powtórzeń (opcjonalnie): nie oceniono ▾")
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.runOnIdle {
            val entries = WorkoutSessionStore.read(context).single().entries
            check(writes == 2 && entries[0].done && entries[0].rir == 1 && entries[1].done && entries[1].rir == null)
            check(!entries[2].done && entries[2].rir == null)
        }
    }
}
