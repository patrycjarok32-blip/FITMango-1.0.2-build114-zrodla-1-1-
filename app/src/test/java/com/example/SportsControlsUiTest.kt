package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.ActivityRing
import com.example.ui.components.RestTimerCard
import com.example.ui.theme.MojaDietaAiTheme
import androidx.compose.foundation.layout.Column
import androidx.test.core.app.ApplicationProvider
import android.content.Context
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class SportsControlsUiTest {
    @Test fun historyPermissionsAndRefreshAreDirectlyAvailableWithoutDiaryTabs() {
        var permissions = false
        var refreshed = false
        compose.setContent { MojaDietaAiTheme { com.example.ui.screens.SportsHistoryControls(false, { permissions = true }, { refreshed = true }) } }
        compose.onNodeWithText("Dziennik").assertDoesNotExist()
        compose.onNodeWithText("Plan").assertDoesNotExist()
        compose.onNodeWithTag("sport_permissions").performClick()
        compose.onNodeWithTag("sport_refresh").performClick()
        org.junit.Assert.assertTrue(permissions)
        org.junit.Assert.assertTrue(refreshed)
    }
    @Test fun anotherReadCannotBeStartedWhileHistoryIsLoading() {
        compose.setContent { MojaDietaAiTheme { com.example.ui.screens.SportsHistoryControls(true, {}, {}) } }
        compose.onNodeWithTag("sport_permissions").assertIsNotEnabled()
        compose.onNodeWithTag("sport_refresh").assertIsNotEnabled()
        compose.onNodeWithText("Odczyt…").assertExists()
    }

    @Test fun sportSixTodayKeepsWatchActivitySeparateFromPlannedWorkouts() {
        val today = java.time.LocalDate.of(2026, 11, 16)
        val start = today.atTime(18, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val session = com.example.viewmodel.SportSession(
            "health-connect-test", "Cardio", start.toString(),
            start.plusSeconds(48 * 60L).toString(), "Health Connect"
        )
        val data = com.example.viewmodel.SportsData(history = listOf(session))
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.SportTodayDashboard(
                    today, data, emptyList(), null, {}, {}, {}, {}
                )
            }
        }
        compose.onNodeWithTag("sport_watch_sync_status").assertExists()
        compose.onNodeWithText("Z zegarka", substring = true).assertExists()
        compose.onNodeWithTag("sport_recorded_toggle").performClick()
        compose.onNodeWithText("Z zegarka", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("sport_recorded_toggle").performClick()
        compose.onNodeWithText("Z zegarka", substring = true).assertExists()
        compose.onNodeWithText("Niepowiązana z planem").assertExists()
        compose.onNodeWithText("Połącz z sesją").assertExists()
        compose.onNodeWithTag("sport_recorded_today").assertExists()
        compose.onNodeWithText("1 aktywności • 48 min").assertExists()
        compose.onNodeWithText("Brak zaplanowanej sesji").assertExists()
        compose.onNodeWithText("Sesje z planu: 0 / 0").assertDoesNotExist()
    }

    @Test fun watchLinkRequiresAnExplicitCompatibleSessionChoice() {
        val day = java.time.LocalDate.of(2026, 11, 16)
        val start = day.atTime(18, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val run = com.example.viewmodel.SportSession("watch-run", "Long Run",
            start.toString(), start.plusSeconds(3600).toString(), "Health Connect", distanceKm = 10.0)
        val plans = listOf(
            com.example.viewmodel.SportPlan(day.toString(), "Long Run", false, category = "Cardio", sessionId = "long"),
            com.example.viewmodel.SportPlan(day.toString(), "Easy Run", false, category = "Cardio", sessionId = "easy"),
            com.example.viewmodel.SportPlan(day.toString(), "Stretching", false, category = "Mobilność i stretching", sessionId = "stretch"),
        )
        val state = androidx.compose.runtime.mutableStateOf(com.example.viewmodel.SportsData(plans = plans, history = listOf(run)))
        compose.setContent { MojaDietaAiTheme {
            com.example.ui.components.SportWatchActivities(listOf(run), state.value, emptyList(), false) { plan, record ->
                state.value = state.value.copy(linkedActivities = mapOf(plan to record))
            }
        } }
        compose.onNodeWithText("Bieg z zegarka").assertExists()
        compose.onNodeWithTag("sport_record_glyph_RUN").assertExists()
        compose.onNodeWithTag("sport_record_metrics_watch-run").assertTextEquals("10 km · 60 min · 6:00 /km")
        compose.onNodeWithTag("sport_watch_link_watch-run").performClick()
        compose.onNodeWithTag("sport_watch_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("sport_watch_option_stretch").assertDoesNotExist()
        compose.onNodeWithTag("sport_watch_option_long").performClick()
        compose.onNodeWithTag("sport_watch_confirm").performClick()
        compose.onNodeWithText("Zaliczono: Long Run").assertExists()
        compose.onNodeWithTag("sport_watch_link_watch-run").assertDoesNotExist()
    }

    @Test fun compactSyncLinkRequiresExplicitSelectionAndDoesNotDuplicateHistory() {
        val day = java.time.LocalDate.of(2025, 10, 19)
        val start = day.atTime(18, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val record = com.example.viewmodel.SportSession("watch-run", "Bieganie", start.toString(),
            start.plusSeconds(3600).toString(), "Health Connect", distanceKm = 10.0)
        val data = androidx.compose.runtime.mutableStateOf(com.example.viewmodel.SportsData(
            history = listOf(record), updated = start.plusSeconds(3700).toEpochMilli(),
            plans = listOf(
                com.example.viewmodel.SportPlan(day.toString(), "Long Run", false, category = "Cardio", sessionId = "long"),
                com.example.viewmodel.SportPlan(day.toString(), "Easy Run", false, category = "Cardio", sessionId = "easy"),
            ),
        ))
        var requestedLink: Pair<String, String>? = null
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.SportWatchSyncStatus(data.value, emptyList(), false) { plan, activity ->
                    requestedLink = plan to activity
                }
            }
        }
        compose.onNodeWithTag("sport_sync_link").performClick()
        compose.onNodeWithTag("sport_watch_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("sport_watch_option_long").performClick()
        compose.onNodeWithTag("sport_watch_confirm").performClick()
        compose.onNodeWithTag("sport_watch_linked_watch-run").assertDoesNotExist()
        compose.runOnIdle {
            org.junit.Assert.assertEquals("long" to record.id, requestedLink)
            data.value = data.value.copy(linkedActivities = mapOf(requireNotNull(requestedLink)))
        }
        compose.onNodeWithTag("sport_watch_linked_watch-run").assertExists()
        compose.onNodeWithText("Zaliczono: Long Run").assertExists()
        compose.onNodeWithTag("sport_sync_link").assertDoesNotExist()
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(record), data.value.history) }
    }

    @Test fun watchCardUsesRowerStrengthAndTreadmillIconsWithoutManualLogging() {
        val start = java.time.Instant.parse("2026-12-26T14:00:00Z")
        val base = com.example.viewmodel.SportSession("row", "Wioślarz",
            start.toString(), start.plusSeconds(600).toString(), "Health Connect",
            activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE)
        val records = listOf(base,
            base.copy(id = "strength", title = "Trening siłowy",
                activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING),
            base.copy(id = "belt", title = "Bieg na bieżni",
                activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL))
        val data = com.example.viewmodel.SportsData(history = records)
        compose.setContent { MojaDietaAiTheme {
            com.example.ui.components.SportWatchActivities(records, data, emptyList(), false) { _, _ -> }
        } }
        compose.onNodeWithText("Aktywności z zegarka").assertExists()
        compose.onNodeWithTag("sport_watch_header_glyph", useUnmergedTree = true).assertExists()
        listOf("ROWING", "STRENGTH", "TREADMILL").forEach { glyph ->
            compose.onNodeWithTag("sport_record_glyph_$glyph", useUnmergedTree = true).assertExists()
        }
        compose.onNodeWithTag("sport_record_glyph_CARDIO", useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithText("Dodaj wykonaną aktywność").assertDoesNotExist()
        compose.onNodeWithTag("sport_watch_link_row").assertExists()
        compose.runOnIdle { org.junit.Assert.assertEquals(records, data.history) }
    }

    @get:Rule val compose = createComposeRule()
    @Test fun activityGoalAndTimerActionsRemainVisibleWithoutAnimationLoops() {
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("FITMangoRestTimer", 0).edit().clear().commit()
        compose.setContent { MojaDietaAiTheme { Column { ActivityRing(2, 3); RestTimerCard() } } }
        compose.onNodeWithText("2/3").assertExists()
        compose.onNodeWithText("60s").assertExists()
        compose.onNodeWithText("90s").assertExists()
        compose.onNodeWithText("120s").assertExists()
        compose.onNodeWithText("Wyzeruj").performClick()
        compose.onNodeWithTag("rest_timer").assertTextEquals("Przerwa między seriami • 0:00")
    }

    @Test fun calisthenicsWatchRowOffersSameDayStrengthAndConfirmsOneLink() {
        val day = java.time.LocalDate.of(2026, 12, 7)
        val start = day.atTime(19, 12).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val record = com.example.viewmodel.SportSession(
            "watch-calisthenics", "Kalistenika", start.toString(), start.plusSeconds(26 * 60L).toString(),
            "Health Connect", activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS,
        )
        val strength = com.example.viewmodel.SportPlan(day.toString(), "Góra ciała", false, sessionId = "strength")
        val run = com.example.viewmodel.SportPlan(day.toString(), "Bieg", false, category = "Cardio", sessionId = "run")
        val state = androidx.compose.runtime.mutableStateOf(
            com.example.viewmodel.SportsData(plans = listOf(strength, run), history = listOf(record))
        )
        compose.setContent {
            MojaDietaAiTheme {
                com.example.ui.components.SportWatchActivities(listOf(record), state.value, emptyList(), false) { plan, activity ->
                    state.value = state.value.copy(linkedActivities = mapOf(plan to activity))
                }
            }
        }
        compose.onNodeWithTag("sport_watch_link_watch-calisthenics").performClick()
        compose.onNodeWithTag("sport_watch_option_run").assertDoesNotExist()
        compose.onNodeWithTag("sport_watch_confirm").assertIsNotEnabled()
        compose.onNodeWithTag("sport_watch_option_strength").performClick()
        compose.onNodeWithTag("sport_watch_confirm").performClick()
        compose.onNodeWithText("Zaliczono: Góra ciała").assertExists()
        compose.runOnIdle { org.junit.Assert.assertEquals(listOf(record), state.value.history) }
    }
}
