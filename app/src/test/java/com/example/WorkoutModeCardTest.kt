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
        val focus = com.example.ui.components.treadmillFocus(session)
        val plan = com.example.ui.components.treadmillGuidedPlan(session, listOf(session), null)
        check(focus == com.example.viewmodel.PostStrengthTreadmill.Focus.UPPER)
        check(plan.maximumIncline > 1) // Unrated, known light upper-body session is not forced flat.
        val choices = com.example.viewmodel.PostStrengthTreadmillVideo.choicesForSession(session,
            listOf(session), { com.example.ui.components.treadmillFocus(it) }, plan = plan, recoveryCaution = false)
        check(choices.size > 6)
        fun stageLine(stage: com.example.viewmodel.PostStrengthTreadmill.Stage) =
            "${stage.name} · ${stage.minutes} min · ${stage.speed} km/h · ${stage.incline}"
        compose.onNodeWithTag("post_strength_treadmill_variant").assertTextEquals(plan.variant.label)
        compose.onNodeWithTag("mango_post_strength_cue").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_control").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_video_open").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_details").performScrollTo().performClick()
        val hill = plan.stages.maxBy { it.incline.removeSuffix("%").toInt() }
        compose.onNodeWithText(stageLine(hill)).assertExists()
        compose.onNodeWithText("Rozpocznij marsz").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_recommended_peak").assertTextEquals("Sugerowany szczyt: ${plan.maximumIncline}% • limit: 12%")
        compose.onNodeWithTag("post_strength_treadmill_video_title").assertTextEquals(choices.first().title)
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.runOnIdle { check(opened == listOf(choices.first().url)) }
        compose.onNodeWithTag("post_strength_treadmill_video_next").performScrollTo().performClick()
        val seventh = choices[6]
        compose.onNodeWithTag("post_strength_treadmill_video_choice_${seventh.id}").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_treadmill_video_title").assertTextEquals(seventh.title)
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.runOnIdle { check(opened.last() == seventh.url && opened.first() != opened.last()) }
        compose.onNodeWithTag("post_strength_treadmill_video_search").performScrollTo().performClick()
        compose.runOnIdle { check(opened.last().startsWith("https://www.youtube.com/results?search_query=")) }
        compose.onNodeWithTag("post_strength_treadmill_timer").assertDoesNotExist()
        compose.onNodeWithTag("post_strength_treadmill_limit_edit").performScrollTo().performClick()
        compose.onNodeWithTag("treadmill_incline_limit").performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        compose.onNodeWithText("Użyj limitu").performClick()
        compose.onNodeWithText(stageLine(plan.withInclineLimit(1).stages.first { it.name == hill.name })).assertExists()
        compose.onNodeWithTag("post_strength_treadmill_recommended_peak").assertTextEquals("Sugerowany szczyt: 1% • limit: 1%")
        compose.onNodeWithText("Limit nachylenia: 1%").performScrollTo().performClick()
        compose.onNodeWithText("Użyj sugestii").performClick()
        compose.onNodeWithText(stageLine(hill)).assertExists()
        compose.onNodeWithTag("post_strength_treadmill_recommended_peak").assertTextEquals("Sugerowany szczyt: ${plan.maximumIncline}% • limit: 12%")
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
