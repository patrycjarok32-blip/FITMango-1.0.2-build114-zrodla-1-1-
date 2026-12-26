package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.WorkoutModeCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.PlannedExercise
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class WorkoutModeCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun startsRestOnlyAfterPersistenceAndKeepsTotalSetCount() {
        val day = "2026-12-04"
        val plan = SportPlan(day, "PULL", false, listOf(PlannedExercise("Wiosłowanie", 2, 8, 90)), sessionId = "plan")
        var session by mutableStateOf(WorkoutSession("workout", day, "PULL", System.currentTimeMillis(),
            (1..2).map { WorkoutEntry("Wiosłowanie", it, 8, 20.0, false) }, plannedSessionId = plan.sessionId))
        var commit: (() -> Unit)? = null
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(session), SportsData(plans = listOf(plan)), busy = false,
                            onStart = {}, onEntry = { _, index, reps, kg, done, onSaved ->
                                commit = {
                                    session = session.copy(entries = session.entries.mapIndexed { i, row ->
                                        if (i == index) row.copy(reps = reps, kg = kg, done = done) else row
                                    })
                                    onSaved()
                                }
                            }, onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_dot_0_open", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("workout_illustration_toggle").assertExists()
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_dot_0_saved", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("workout_rest_timer").assertDoesNotExist()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 0 z 2 serii")
        compose.runOnIdle { requireNotNull(commit).invoke() }
        compose.onNodeWithTag("workout_rest_timer").assertExists()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 1 z 2 serii")
        compose.onNodeWithTag("workout_dot_0_saved", useUnmergedTree = true).assertExists()
        compose.onNodeWithTag("workout_dot_1_open", useUnmergedTree = true).assertExists()
    }

    @Test fun strengthCoachUsesSavedSetsAndOpensAnEditableDraftOnlyOnTap() {
        val day = "2026-12-20"
        val exercise = "Floor press"
        val active = WorkoutSession("current", day, "PUSH", 300,
            (1..3).map { WorkoutEntry(exercise, it, 8, 0.0, false) })
        val history = (1..2).map { n ->
            WorkoutSession("past$n", "2026-12-1$n", "PUSH", n * 50L,
                (1..3).map { WorkoutEntry(exercise, it, 9, 20.0, true) }, ended = n * 100L, effort = 6)
        }
        var draft: String? = null
        var writes = 0
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WorkoutModeCard(day, null, listOf(active) + history, SportsData(), busy = false,
                        onStart = {}, onEntry = { _, _, _, _, _, _ -> writes++ },
                        onFinish = { _, _, _ -> writes++ }, onPause = { _, _ -> },
                        onDiscard = {}, onReplaceExercise = { _, _, _ -> },
                        onAskProgressionAi = { draft = it })
                }
            }
        }
        compose.onNodeWithTag("workout_last_load").assertTextEquals("Ostatni ciężar: 20 kg × 9 powt.")
        compose.onNodeWithTag("strength_load_coach_quick").assertTextEquals("Mango Trener: Rozważ mały wzrost (maks. 21 kg), przy dobrej technice i bez bólu.")
        compose.onNodeWithTag("strength_load_coach_ceiling").assertDoesNotExist()
        compose.runOnIdle { check(draft == null && writes == 0) }
        compose.onNodeWithTag("strength_load_coach_open").performScrollTo().performClick()
        compose.onNodeWithTag("strength_load_coach_ceiling").assertTextEquals("20 kg → najwyżej 21 kg")
        compose.runOnIdle { check(draft == null && writes == 0) }
        compose.onNodeWithTag("strength_load_coach_ai").performScrollTo().performClick()
        compose.runOnIdle { check(draft?.contains("Floor press") == true && writes == 0) }
    }

    @Test fun quickCoachUpdatesForNextExerciseBeforeAnySetIsSaved() {
        val day = "2026-12-20"
        val first = "Floor press"
        val second = "Floor press neutral"
        var session by mutableStateOf(WorkoutSession("current", day, "PUSH", 300,
            listOf(WorkoutEntry(first, 1, 8, 0.0, false), WorkoutEntry(second, 1, 8, 0.0, false))))
        val history = (1..2).map { n ->
            WorkoutSession("past$n", "2026-12-1$n", "PUSH", n * 50L,
                listOf(WorkoutEntry(first, 1, 8, 20.0, true), WorkoutEntry(second, 1, 7, 12.5, true)),
                ended = n * 100L, effort = 6)
        }
        var writes = 0
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, null, listOf(session) + history, SportsData(), busy = false,
                            onStart = {},
                            onEntry = { _, index, _, _, _, onSaved ->
                                writes++
                                session = session.copy(entries = session.entries.mapIndexed { i, row ->
                                    if (i == index) row.copy(done = true, kg = 20.0) else row
                                })
                                onSaved()
                            },
                            onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {},
                            onReplaceExercise = { _, _, _ -> })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_last_load").assertTextEquals("Ostatni ciężar: 20 kg × 8 powt.")
        compose.onNodeWithTag("strength_load_coach_quick").assertTextEquals("Mango Trener: Ten sam ciężar; rozważ +1 powt. przy dobrej technice.")
        compose.runOnIdle { check(writes == 0) }
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_last_load").assertTextEquals("Ostatni ciężar: 12,5 kg × 7 powt.")
        compose.onNodeWithTag("strength_load_coach_quick").assertTextEquals("Mango Trener: Utrzymaj obciążenie — najpierw osiągnij cel powtórzeń.")
        compose.onNodeWithTag("strength_load_coach_ceiling").assertDoesNotExist()
        compose.runOnIdle { check(writes == 1 && !session.entries.last().done) }
    }

    @Test fun effortCanBeExplicitlySixAndDoesNotCarryToTheNextSession() {
        val day = "2026-12-04"
        var session by mutableStateOf(WorkoutSession("first", day, "PULL", System.currentTimeMillis(),
            listOf(WorkoutEntry("Wiosłowanie w opadzie tułowia", 1, 8, 20.0, true))))
        val ratings = mutableListOf<Pair<String, Int>>()
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    WorkoutModeCard(day, null, listOf(session), SportsData(), busy = false,
                        onStart = {}, onEntry = { _, _, _, _, _, _ -> },
                        onFinish = { id, effort, _ -> ratings.add(id to effort) },
                        onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> })
                }
            }
        }

        compose.onNodeWithText("🏁 Zakończ trening").performScrollTo().performClick()
        compose.onNodeWithText("Odczuwalny wysiłek: nie oceniono").assertExists()
        compose.onNodeWithTag("workout_effort_slider").performSemanticsAction(SemanticsActions.SetProgress) { it(6f) }
        compose.onNodeWithText("Odczuwalny wysiłek: 6/10").assertExists()
        compose.onNodeWithText("Zakończ i zapisz").performClick()
        compose.runOnIdle { session = session.copy(id = "second") }

        compose.onNodeWithText("🏁 Zakończ trening").performScrollTo().performClick()
        compose.onNodeWithText("Odczuwalny wysiłek: nie oceniono").assertExists()
        compose.onNodeWithText("Zakończ i zapisz").performClick()
        compose.runOnIdle { check(ratings == listOf("first" to 6, "second" to 0)) }
    }

    @Test fun offersTreadmillOnlyAfterSuccessfulFinishWithoutStartingIt() {
        val day = "2026-12-04"
        val active = WorkoutSession("saved-strength", day, "PULL", System.currentTimeMillis(),
            listOf(WorkoutEntry("Wiosłowanie w opadzie tułowia", 1, 8, 20.0, true)))
        var session by mutableStateOf(active)
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) { opened.add(uri) }
        }
        var commit: (() -> Unit)? = null
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true, LocalUriHandler provides handler) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, null, listOf(session), SportsData(), busy = false,
                            onStart = {}, onEntry = { _, _, _, _, _, _ -> },
                            onFinish = { _, effort, onSaved ->
                                commit = {
                                    session = session.copy(ended = System.currentTimeMillis(), effort = effort)
                                    onSaved()
                                }
                            }, onPause = { _, _ -> }, onDiscard = {}, onReplaceExercise = { _, _, _ -> })
                    }
                }
            }
        }
        compose.onNodeWithTag("post_strength_treadmill").assertDoesNotExist()
        compose.onNodeWithText("🏁 Zakończ trening").performScrollTo().performClick()
        compose.onNodeWithText("Zakończ i zapisz").performClick()
        compose.onNodeWithTag("post_strength_treadmill").assertDoesNotExist()
        compose.runOnIdle { requireNotNull(commit).invoke() }
        compose.onNodeWithTag("workout_small_success").assertExists()
        compose.onNodeWithTag("post_strength_treadmill").assertExists()
        compose.onNodeWithTag("workout_saved_map_toggle").assertExists()
        compose.runOnIdle { check(session.effort == 0) }
        compose.onNodeWithText("Zobacz ostatni trening: PULL").assertDoesNotExist()
        compose.onNodeWithText("Spokojny marsz").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_control").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_video_open").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_details").performScrollTo().performClick()
        compose.onNodeWithText("Pierwszy marsz · 4 min · 2–2,5 km/h · 1%").assertExists()
        compose.onNodeWithText("Rozpocznij marsz").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_video_title").assertTextEquals("20 min · marsz i odpoczynek (Sunny • Brittany)")
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.runOnIdle { check(opened == listOf("https://www.youtube.com/watch?v=Br1cFpHWIRM")) }
        compose.onNodeWithTag("post_strength_treadmill_video_next").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_treadmill_video_title").assertTextEquals("20 min + schłodzenie · marsz z trenerką (TreadChic)")
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.runOnIdle { check(opened.last() == "https://www.youtube.com/watch?v=odFf2WLrO9I") }
        compose.onNodeWithTag("post_strength_treadmill_video_search").performScrollTo().performClick()
        compose.runOnIdle { check(opened.last().startsWith("https://www.youtube.com/results?search_query=")) }
        compose.onNodeWithTag("post_strength_treadmill_timer").assertDoesNotExist()
        compose.onNodeWithText("Ustaw limit nachylenia").performScrollTo().performClick()
        compose.onNodeWithTag("treadmill_incline_limit").performSemanticsAction(SemanticsActions.SetProgress) { it(12f) }
        compose.onNodeWithText("Użyj limitu").performClick()
        compose.onNodeWithText("Pierwszy marsz · 4 min · 2–2,5 km/h · 1%").assertExists()
        compose.onNodeWithText("Limit nie zwiększa sugestii. Maks. w tym marszu: 1%.").assertExists()
        compose.onNodeWithText("Limit nachylenia: 12%").performScrollTo().performClick()
        compose.onNodeWithText("Użyj sugestii").performClick()
        compose.onNodeWithText("Pierwszy marsz · 4 min · 2–2,5 km/h · 1%").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_timer").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_details").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_treadmill_control").assertDoesNotExist()
        compose.runOnIdle {
            TreadmillTimer.toggle(active.id,
                com.example.viewmodel.PostStrengthTreadmill.suggest(com.example.viewmodel.PostStrengthTreadmill.Focus.UPPER, 0),
                android.os.SystemClock.elapsedRealtime())
        }
        compose.onNodeWithTag("post_strength_treadmill_progress").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_guidance").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_next").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_control").performScrollTo().performClick()
        compose.onNodeWithText("Wznów marsz").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_dismiss").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_treadmill").assertDoesNotExist()
    }
    @Test fun addsAdditionalSeriesToCompletedExerciseAndAfterAllSeriesAndSavesPlan() {
        val day = "2026-12-04"
        val plan = SportPlan(day, "LEGS", false, listOf(
            PlannedExercise("Goblet squat", 1, 8, 90), PlannedExercise("Glute bridge", 1, 10, 60)
        ), sessionId = "legs")
        var session by mutableStateOf(WorkoutSession("legs-session", day, "LEGS", System.currentTimeMillis(),
            listOf(WorkoutEntry("Goblet squat", 1, 8, 15.0, true),
                WorkoutEntry("Glute bridge", 1, 10, 10.0, false)), plannedSessionId = plan.sessionId))
        var sportData by mutableStateOf(SportsData(plans = listOf(plan)))
        var appended = 0
        var savedIndex = -1
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        WorkoutModeCard(day, plan, listOf(session), sportData, busy = false,
                            onStart = {}, onEntry = { _, index, reps, kg, done, onSaved ->
                                savedIndex = index
                                session = session.copy(entries = session.entries.mapIndexed { i, entry ->
                                    if (i == index) entry.copy(reps = reps, kg = kg, done = done) else entry
                                })
                                onSaved()
                            }, onFinish = { _, _, _ -> }, onPause = { _, _ -> }, onDiscard = {},
                            onReplaceExercise = { _, _, _ -> }, onAppendSet = { id, exercise, onSaved ->
                                check(id == session.id)
                                session = com.example.viewmodel.WorkoutSessionStore.appendSet(session, exercise)
                                sportData = com.example.viewmodel.PermanentSetCounts.save(sportData, session, exercise, listOf(session), java.time.LocalDate.parse(day))
                                appended++
                                onSaved()
                            })
                    }
                }
            }
        }
        compose.onNodeWithTag("workout_add_set_other").performScrollTo().performClick()
        compose.onNodeWithTag("workout_add_set_choice_0").performClick()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 1 z 3 serii")
        compose.onNodeWithText("Seria 2 z 2 • zapisano 1").assertExists()
        compose.runOnIdle {
            check(appended == 1 && session.entries.last().exercise == "Goblet squat")
            check(!session.entries.last().done && plan.exercises.all { it.sets == 1 })
            check(sportData.plans.single().exercises.map { it.sets } == listOf(2, 1))
        }
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.runOnIdle { check(savedIndex == 2 && session.entries.last().done) }
        compose.onNodeWithTag("workout_save_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 3 z 3 serii")
        compose.onNodeWithTag("workout_add_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_add_set_choice_1").performClick()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 3 z 4 serii")
        compose.onNodeWithText("Seria 2 z 2 • zapisano 1").assertExists()
        compose.runOnIdle { check(appended == 2 && !session.entries.last().done && session.entries.last().exercise == "Glute bridge") }
        compose.onNodeWithTag("workout_add_set").performScrollTo().performClick()
        compose.onNodeWithTag("workout_saved_set_count").assertTextEquals("Zapisano 3 z 5 serii")
        compose.runOnIdle {
            check(appended == 3 && session.entries.last().number == 3 && !session.entries.last().done)
            check(sportData.plans.single().exercises.map { it.sets } == listOf(2, 3))
        }
    }
}
