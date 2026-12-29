package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.SportTodayDashboard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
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
        compose.onNodeWithTag("mango_strength_art").assertIsDisplayed()
        compose.onAllNodesWithTag("sport5_start").assertCountEquals(1)
        compose.onNodeWithTag("sport7_add").assertDoesNotExist()
        compose.onNodeWithText("Dodaj sesję", substring = true).assertDoesNotExist()
        compose.onAllNodesWithText("PULL", useUnmergedTree = true).assertCountEquals(1)
        compose.onNodeWithText("Ten tydzień").assertDoesNotExist()
        compose.onNodeWithText("Historia treningów").assertDoesNotExist()
        compose.onNodeWithTag("sport_today_completion").assertExists()
        compose.onNodeWithText("Rozpocznij trening").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(pull to "pull", primary) }
        listOf("pull", "run", "stretch").forEach { compose.onNodeWithTag("sport_today_session_$it").assertExists() }
        compose.onAllNodesWithText("Zaplanowano", useUnmergedTree = true).assertCountEquals(3)
        compose.onNodeWithTag("sport_today_session_stretch").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("stretch", opened) }
    }

    @Test fun plannedRestShowsMascotInsteadOfEmptyCompletion() {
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
        compose.onNodeWithTag("mango_rest_day_art").assertExists()
        compose.onNodeWithTag("mango_strength_art").assertDoesNotExist()
        compose.onNodeWithText("Dziś regeneracja").assertExists()
        compose.onNodeWithTag("sport_today_completion").assertDoesNotExist()
        compose.onNodeWithText("Sesje z planu: 0 / 0").assertDoesNotExist()
        compose.onNodeWithText("Zobacz plan").assertExists()
    }

    @Test fun allFourSectionsAreVisibleWithoutHorizontalScrolling() {
        var selected = "today"
        compose.setContent { MojaDietaAiTheme {
            com.example.ui.components.SportSectionNavigation("today") { selected = it }
        } }
        listOf("today", "training", "session", "progress").forEach { key ->
            compose.onNodeWithTag("sport_${key}_tab").assertIsDisplayed().performClick()
            compose.runOnIdle { assertEquals(key, selected) }
        }
    }

    @Test fun finishedStrengthOffersCardioAgainFromTodayWithoutStartingAnotherSession() {
        val today = LocalDate.parse("2026-12-04")
        val workout = com.example.viewmodel.WorkoutSession("done", today.toString(), "PULL", 10,
            listOf(com.example.viewmodel.WorkoutEntry("Floor press", 1, 8, 20.0, true)), ended = 100, effort = 3)
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(today, SportsData(), listOf(workout), null, {}, {}, {}, {})
            }
        } }
        compose.onNodeWithTag("sport_today_post_strength_cardio").performScrollTo().performClick()
        compose.onNodeWithText("Cardio po: PULL").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_video_title").assertExists()
        compose.onNodeWithText("Rozpocznij marsz").assertExists()
        compose.onNodeWithTag("post_strength_treadmill_timer").assertDoesNotExist()
        compose.onNodeWithText("Wróć do dnia").performClick()
        compose.onNodeWithText("Cardio po: PULL").assertDoesNotExist()
    }

    @Test fun weekPanelShowsOnlySelectedDayAndOpensWithoutManualSessionEntry() {
        val today = LocalDate.parse("2026-12-04")
        val nextDay = today.plusDays(1)
        val selected = androidx.compose.runtime.mutableStateOf(today)
        var opened: LocalDate? = null
        val plans = listOf(
            SportPlan(today.toString(), "PUSH", false, listOf(PlannedExercise("Floor press", 3, 10))),
            SportPlan(nextDay.toString(), "Bieg spokojny", false, category = "Cardio"),
            SportPlan(nextDay.toString(), "Stretching", false, category = "Mobilność i stretching")
        )
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.example.ui.components.SportWeekPanel(today, selected.value, SportsData(plans = plans), emptyList(),
                    onSelectDay = { selected.value = it }, onOpenDay = { opened = it })
            }
        } }
        compose.onNodeWithText("PUSH").assertExists()
        listOf("STRENGTH", "RUN", "MOBILITY").forEach { glyph ->
            compose.onNodeWithTag("sport_day_glyph_$glyph", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithText("Bieg spokojny").assertDoesNotExist()
        compose.onNodeWithTag("sport_plan_day_$nextDay").performClick()
        compose.onNodeWithText("PUSH").assertDoesNotExist()
        compose.onNodeWithText("Bieg spokojny").assertExists()
        compose.onNodeWithText("Stretching").assertExists()
        compose.onNodeWithText("Otwórz dzień").performScrollTo().performClick()
        compose.onNodeWithTag("add_training_day_$nextDay").assertDoesNotExist()
        compose.onNodeWithText("Zaplanuj sesję").assertDoesNotExist()
        compose.onNodeWithTag("sport_plan_session_form").assertDoesNotExist()
        compose.runOnIdle { assertEquals(nextDay, opened) }
        compose.onNodeWithTag("sport_week_next").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(nextDay.plusWeeks(1), selected.value) }
        compose.onNodeWithText("Bieg spokojny").assertDoesNotExist()
        compose.onNodeWithText("Do dziś").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(today, selected.value) }
    }

    @Test fun watchReadDisablesOnlyRefreshAndDoesNotBlockStrengthStart() {
        val date = LocalDate.parse("2026-12-26")
        val plan = SportPlan(date.toString(), "PUSH", false,
            listOf(PlannedExercise("Floor press", 3, 10)), sessionId = "push")
        var started = false
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(date, SportsData(plans = listOf(plan)), emptyList(), null,
                    {}, {}, {}, {}, busy = false, refreshing = true,
                    onPrimaryPlan = { _, _ -> started = true }, onRefresh = {})
            }
        } }
        compose.onNodeWithTag("sport_today_watch_refresh").assertIsNotEnabled()
        compose.onNodeWithText("Odczyt…").assertExists()
        compose.onNodeWithText("Rozpocznij trening").assertIsEnabled().performClick()
        compose.runOnIdle { assertEquals(true, started) }
    }

    @Test fun emptyTodayOpensPlanRatherThanManualActivityForm() {
        val date = LocalDate.parse("2026-12-26")
        var openedPlan = false
        compose.setContent { MojaDietaAiTheme {
            SportTodayDashboard(date, SportsData(), emptyList(), null, {}, { openedPlan = true }, {}, {})
        } }
        compose.onNodeWithText("Zobacz plan").assertExists().performClick()
        compose.onNodeWithTag("sport7_add").assertDoesNotExist()
        compose.onNodeWithTag("sport_plan_session_form").assertDoesNotExist()
        compose.runOnIdle { assertEquals(true, openedPlan) }
    }

    @Test fun weekPanelOffersAccessToImportedWatchActivityWithoutManualSessionForm() {
        val day = LocalDate.parse("2026-12-04")
        val start = day.atTime(17, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val watch = SportSession("watch-run", "Bieg", start.toString(),
            start.plusSeconds(1800).toString(), "Health Connect",
            activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)
        var opened: LocalDate? = null
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                com.example.ui.components.SportWeekPanel(day, day, SportsData(history = listOf(watch)), emptyList(),
                    onSelectDay = {}, onOpenDay = { opened = it })
            }
        } }
        compose.onNodeWithText("Brak zaplanowanych treningów").assertExists()
        compose.onNodeWithText("Z dziennika / zegarka: 1", substring = true).assertExists()
        compose.onNodeWithText("Zaplanuj sesję").assertDoesNotExist()
        compose.onNodeWithTag("sport_plan_session_form").assertDoesNotExist()
        compose.onNodeWithText("Otwórz dzień").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(day, opened) }
    }

    @Test fun completedLegsCardLinksExactWatchRecordWithExplicitChoice() {
        val day = LocalDate.parse("2026-12-04")
        val start = day.atTime(17, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val plan = SportPlan(day.toString(), "LEGS — dom", false,
            listOf(PlannedExercise("Przysiad", 3, 10)), sessionId = "legs")
        val local = WorkoutSession("leg-log", day.toString(), plan.title, start.minusSeconds(300).toEpochMilli(),
            listOf(WorkoutEntry("Przysiad", 1, 10, 20.0, true)), ended = start.plusSeconds(2400).toEpochMilli(),
            plannedSessionId = plan.sessionId)
        val watch = SportSession("watch-legs", "Trening siłowy", start.toString(),
            start.plusSeconds(2200).toString(), "Health Connect",
            activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)
        val state = androidx.compose.runtime.mutableStateOf(SportsData(plans = listOf(plan), history = listOf(watch)))
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    SportTodayDashboard(day, state.value, listOf(local), null, {}, {}, {}, {},
                        onLinkActivity = { target, record ->
                            state.value = PlannedActivityMatching.applyLink(target, record, state.value, listOf(local))
                        })
                }
            }
        }
        compose.onNodeWithText("Sesje z planu: 1 / 1").assertExists()
        compose.onNodeWithTag("sport_watch_link_watch-legs").performScrollTo().performClick()
        compose.onNodeWithTag("sport_watch_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("sport_watch_option_workout:leg-log").performClick()
        compose.onNodeWithTag("sport_watch_confirm").performClick()
        compose.onNodeWithTag("sport_watch_linked_watch-legs").assertExists()
        compose.onNodeWithTag("sport_watch_link_watch-legs").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(mapOf(local.id to watch.id), state.value.linkedWorkouts)
            assertEquals(listOf(watch), state.value.history)
            assertEquals(20.0, local.entries.single().kg, 0.001)
        }
    }


    @Test fun todayShowsPlanCardioAndWatchRecordsTogetherWithoutDuplicatingLastSyncRecord() {
        val day = LocalDate.parse("2026-12-26")
        val started = day.atTime(14, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val plan = SportPlan(day.toString(), "PULL", false,
            listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "pull")
        val workout = WorkoutSession("pull-log", day.toString(), plan.title, started.toEpochMilli(),
            listOf(WorkoutEntry("Wiosłowanie", 1, 10, 15.0, true)),
            ended = started.plusSeconds(2400).toEpochMilli(), effort = 3, plannedSessionId = "pull")
        val watch = SportSession("row", "Wioślarz", started.plusSeconds(2600).toString(),
            started.plusSeconds(3200).toString(), "Health Connect",
            activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE)
        val data = SportsData(plans = listOf(plan), history = listOf(watch),
            updated = started.plusSeconds(3400).toEpochMilli())
        var refreshed = false
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(day, data, listOf(workout), 5500L, {}, {}, {}, {},
                    onRefresh = { refreshed = true })
            }
        } }
        compose.onNodeWithTag("sport_today_session_pull").assertExists()
        compose.onNodeWithTag("sport_today_post_strength_cardio").assertExists()
        compose.onNodeWithTag("sport_recorded_today").assertExists()
        compose.onNodeWithTag("sport_record_glyph_ROWING", useUnmergedTree = true).assertExists()
        compose.onAllNodesWithText("Wioślarz", substring = true, useUnmergedTree = true)
            .assertCountEquals(1)
        compose.onNodeWithTag("sport_sync_link").assertDoesNotExist()
        compose.onNodeWithText("Historia treningów").assertDoesNotExist()
        compose.onNodeWithText("Ten tydzień").assertDoesNotExist()
        compose.onNodeWithTag("sport_today_watch_refresh").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, refreshed); assertEquals(listOf(watch), data.history) }
    }

    @Test fun activeWorkoutFromPreviousDayCanResumeWithoutStartingTodaysPlan() {
        val today = LocalDate.parse("2026-12-26")
        val active = WorkoutSession("active", today.minusDays(1).toString(), "PULL", 10,
            listOf(WorkoutEntry("Wiosłowanie", 1, 10, 15.0, true)), plannedSessionId = "yesterday")
        val plan = SportPlan(today.toString(), "LEGS", false,
            listOf(PlannedExercise("Przysiad", 3, 10)), sessionId = "legs")
        var resumed: WorkoutSession? = null
        var started = false
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(today, SportsData(plans = listOf(plan)), listOf(active), null, {}, {}, {}, {},
                    onResume = { resumed = it }, onPrimaryPlan = { _, _ -> started = true })
            }
        } }
        compose.onNodeWithText("Trening w toku · PULL").assertExists()
        compose.onNodeWithTag("sport_today_session_legs").assertExists()
        compose.onNodeWithText("Rozpocznij trening").assertDoesNotExist()
        compose.onNodeWithText("Wróć do treningu").performClick()
        compose.runOnIdle { assertEquals(active, resumed); assertEquals(false, started) }
    }

    @Test fun todayOffersAutomaticRecoveryAndDetailsWithoutManualCheckin() {
        val date = java.time.LocalDate.now()
        val now = java.time.Instant.now().toEpochMilli()
        val data = SportsData(daily = listOf(ActivityDay(date.toString(), steps = 3000,
            sleepMinutes = 300, readAt = now)), updated = now)
        val details = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (details.value) com.example.ui.components.RecoveryCard(data, date)
                else SportTodayDashboard(date, data, emptyList(), 3000L, {}, {}, { details.value = true }, {})
            }
        } }
        compose.onNodeWithTag("sport_today_readiness").performScrollTo().assertExists()
        compose.onNodeWithText("Regeneracja: Rozważ odpoczynek").assertExists()
        compose.onNodeWithTag("sport_today_readiness").performClick()
        compose.onNodeWithTag("readiness_recommendation").assertExists()
        compose.onNodeWithTag("readiness_details").performScrollTo().performClick()
        compose.onNodeWithTag("readiness_steps_evidence").assertExists()
        compose.onNodeWithTag("readiness_training_evidence").assertExists()
        compose.onNodeWithText("Dodaj / popraw samopoczucie", substring = true).assertDoesNotExist()
    }
}
