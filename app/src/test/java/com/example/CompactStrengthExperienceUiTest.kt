package com.example

import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.SportWeekPanel
import com.example.ui.components.WorkoutModeCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CompactStrengthExperienceUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun playerShowsAnOfflineIllustrationActualPreviousSetAndRestOnlyOnCommit() {
        val day = LocalDate.now()
        val exercise = "Frog pumps"
        val plan = SportPlan(day.toString(), "LEGS", false, listOf(PlannedExercise(exercise, 2, 10, 75)),
            sessionId = "compact-legs")
        var active by mutableStateOf(WorkoutSession("active", day.toString(), "LEGS", 300L,
            listOf(WorkoutEntry(exercise, 1, 10, 0.0, false), WorkoutEntry(exercise, 2, 10, 0.0, false)),
            plannedSessionId = plan.sessionId))
        val last = WorkoutSession("past", day.minusDays(3).toString(), "LEGS", 100L,
            listOf(WorkoutEntry(exercise, 1, 11, 17.5, true)), ended = 200L, effort = 3)
        var writes = 0
        var commit: (() -> Unit)? = null
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day.toString(), plan, listOf(active, last), SportsData(plans = listOf(plan)), false,
                            onStart = {}, onEntry = { _, index, reps, kg, done, onSaved ->
                                writes++
                                assertEquals(11, reps)
                                assertEquals(17.5, kg, .001)
                                commit = {
                                    active = active.copy(entries = active.entries.mapIndexed { i, set ->
                                        if (i == index) set.copy(reps = reps, kg = kg, done = done) else set
                                    })
                                    onSaved()
                                }
                            }, onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {},
                            onReplaceExercise = { _, _, _ -> })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_inline_illustration").assertExists()
        compose.waitUntil(10_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("compact_exercise_real_image", useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("compact_exercise_real_image", useUnmergedTree = true)
            .assertContentDescriptionEquals("Ilustracja offline: Frog pumps")
        compose.onNodeWithTag("workout_last_load").assertTextEquals("Ostatni ciężar: 17,5 kg × 11 powt.")
        compose.onNodeWithTag("workout_set_rest_target").assertTextEquals("Po zapisie: automatyczna przerwa 75 s")
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 0 z 2 serii")
        compose.runOnIdle { assertEquals(0, writes) }
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_rest_timer").assertDoesNotExist()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 0 z 2 serii")
        compose.runOnIdle { assertEquals(1, writes); requireNotNull(commit).invoke() }
        compose.onNodeWithTag("workout_rest_timer").assertExists()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 1 z 2 serii")
        compose.runOnIdle { assertFalse(active.entries[1].done); assertEquals(2, active.entries.size) }
    }

    @Test fun selectedWeekPlanShowsActualTargetGroupsAndExpandsWithoutCreatingSessions() {
        val day = LocalDate.parse("2026-12-07")
        val restDay = day.plusDays(1)
        val exercises = listOf("Floor press", "Wiosłowanie w opadzie tułowia", "Frog pumps", "Nieznane ćwiczenie")
            .map { PlannedExercise(it, 2, 8) }
        val plan = SportPlan(day.toString(), "PUSH — test", false, exercises, sessionId = "visual")
        val rest = SportPlan(restDay.toString(), "Regeneracja", true)
        val data = SportsData(plans = listOf(plan, rest))
        var selected by mutableStateOf(day)
        var opened: LocalDate? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportWeekPanel(day, selected, data, emptyList(), { selected = it }, { opened = it })
                }
            }
        }
        compose.onNodeWithTag("strength_plan_groups").assertTextContains("Klatka", substring = true)
        compose.onNodeWithTag("strength_plan_groups").assertTextContains("Plecy", substring = true)
        compose.onNodeWithTag("strength_plan_groups").assertTextContains("Bez przypisanej partii", substring = true)
        compose.onNodeWithTag("strength_plan_exercise_2").assertExists()
        compose.onNodeWithTag("strength_plan_exercise_3").assertDoesNotExist()
        compose.onNodeWithTag("strength_plan_expand").performScrollTo().performClick()
        compose.onNodeWithTag("strength_plan_exercise_3").assertExists()
        compose.onNodeWithTag("strength_plan_expand").performScrollTo().performClick()
        compose.onNodeWithTag("strength_plan_exercise_3").assertDoesNotExist()
        compose.runOnIdle { assertNull(opened); assertEquals(listOf(plan, rest), data.plans); assertTrue(data.history.isEmpty()) }
        compose.onNodeWithTag("sport_plan_day_$restDay").performScrollTo().performClick()
        compose.onNodeWithTag("strength_plan_preview").assertDoesNotExist()
        compose.onNodeWithText("Otwórz dzień").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(restDay, opened) }
    }

    @Test fun preparationShowsCoachAndVisualPlanBeforeExplicitStart() {
        val day = LocalDate.now()
        val plan = SportPlan(day.toString(), "PUSH", false, listOf(PlannedExercise("Floor press", 3, 8)))
        var started: SportPlan? = null
        var writes = 0
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                WorkoutModeCard(day.toString(), plan, emptyList(), SportsData(plans = listOf(plan)), false,
                    onStart = { started = it }, onEntry = { _, _, _, _, _, _ -> writes++ },
                    onFinish = { _, _, _ -> writes++ }, onPause = { _, _ -> }, onDiscard = {},
                    onReplaceExercise = { _, _, _ -> })
            }
        } }
        compose.onNodeWithTag("mango_pre_strength_cue").assertTextContains("Brak pełnych danych", substring = true)
        compose.onNodeWithTag("strength_plan_preview").assertExists()
        compose.runOnIdle { assertNull(started); assertEquals(0, writes) }
        compose.onNodeWithText("▶ Rozpocznij trening").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(plan, started); assertEquals(0, writes) }
    }
    @Test fun homeLegsWeekPlanLoadsAllSixActualOfflineIllustrations() {
        val day = LocalDate.parse("2026-12-30")
        val exercises = ImportedTrainingPrograms.all.first { it.id == "home" }.days
            .first { it.title == "LEGS — dom" }.exercises
        val plan = SportPlan(day.toString(), "LEGS — dom", false, exercises, sessionId = "visual-legs")
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportWeekPanel(day, day, SportsData(plans = listOf(plan)), emptyList(), {}, {})
                }
            }
        }
        compose.waitUntil(15_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("compact_exercise_real_image", useUnmergedTree = true).fetchSemanticsNodes().size == 3
        }
        compose.onNodeWithContentDescription("Ilustracja offline: Zakroki (na stronę)", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("strength_plan_expand").performScrollTo().performClick()
        compose.waitUntil(15_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("compact_exercise_real_image", useUnmergedTree = true).fetchSemanticsNodes().size == 6
        }
        compose.onNodeWithContentDescription("Ilustracja offline: Odwodzenie z mini band", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("Brak zdjęcia").assertCountEquals(0)
    }

    @Test fun activeMiniBandExerciseShowsItsOwnOfflinePicture() {
        val day = LocalDate.now()
        val exercise = "Odwodzenie z mini band"
        val plan = SportPlan(day.toString(), "LEGS — dom", false, listOf(PlannedExercise(exercise, 2, 12)),
            sessionId = "mini-band")
        val active = WorkoutSession("mini-band-session", day.toString(), plan.title, 300L,
            listOf(WorkoutEntry(exercise, 1, 12, 0.0, false), WorkoutEntry(exercise, 2, 12, 0.0, false)),
            plannedSessionId = plan.sessionId)
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WorkoutModeCard(day.toString(), plan, listOf(active), SportsData(plans = listOf(plan)), false,
                        onStart = {}, onEntry = { _, _, _, _, _, _ -> }, onFinish = { _, _, _ -> },
                        onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> })
                }
            }
        }
        compose.waitUntil(15_000) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            compose.onAllNodesWithTag("compact_exercise_real_image", useUnmergedTree = true).fetchSemanticsNodes().size == 1
        }
        compose.onNodeWithTag("compact_exercise_real_image", useUnmergedTree = true)
            .assertContentDescriptionEquals("Ilustracja offline: Odwodzenie z mini band")
        compose.onNodeWithText("Mini band • stojąc").assertExists()
    }

}
