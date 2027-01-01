package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.SportTodayDashboard
import com.example.ui.components.RecoveryCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class SportGentleGuidanceUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun todayWarmupIsUserPacedAndNeverStartsAWorkout() {
        val today = LocalDate.parse("2026-12-26")
        val plan = SportPlan(today.toString(), "LEGS — dom", false,
            listOf(PlannedExercise("Goblet squat", 3, 10)), sessionId = "legs")
        val data = SportsData(plans = listOf(plan))
        var starts = 0
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(today, data, emptyList(), null, {}, {}, {}, {},
                    onPrimaryPlan = { _, _ -> starts++ })
            }
        } }
        compose.onNodeWithTag("sport_today_warmup").performScrollTo().performClick()
        compose.onNodeWithTag("warmup_focus").assertTextEquals("Nogi i pośladki")
        compose.onNodeWithTag("warmup_step_number").assertTextEquals("Krok 1/3 • ok. 1 min")
        compose.onNodeWithTag("warmup_next").performClick()
        compose.onNodeWithTag("warmup_step_title").assertTextEquals("Biodra i kostki")
        compose.onNodeWithTag("warmup_previous").performScrollTo().performClick()
        compose.onNodeWithTag("warmup_step_number").assertTextEquals("Krok 1/3 • ok. 1 min")
        compose.onNodeWithTag("warmup_next").performClick()
        compose.onNodeWithTag("warmup_next").performClick()
        compose.onNodeWithTag("warmup_step_number").assertTextEquals("Krok 3/3 • ok. 2 min")
        compose.onNodeWithTag("warmup_next").performClick()
        compose.onNodeWithTag("warmup_focus").assertDoesNotExist()
        compose.runOnIdle { assertEquals(0, starts); assertEquals(listOf(plan), data.plans); assertEquals(emptyList<SportSession>(), data.history) }
        compose.onNodeWithTag("sport_today_warmup").performScrollTo().performClick()
        compose.onNodeWithTag("warmup_step_number").assertTextEquals("Krok 1/3 • ok. 1 min")
        compose.onNodeWithTag("warmup_close").performClick()
        compose.onNodeWithTag("warmup_focus").assertDoesNotExist()
    }

    @Test fun shortSleepOpensRecoveryAndLeavesPlanUntouched() {
        val today = LocalDate.parse("2026-12-26")
        val plan = SportPlan(today.toString(), "PUSH", false, listOf(PlannedExercise("Pompki", 3, 10)), sessionId = "push")
        val data = SportsData(plans = listOf(plan), daily = listOf(0L, 1L, 4L).map {
            ActivityDay(today.minusDays(it).toString(), sleepMinutes = 300)
        })
        var recoveryOpened = false
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportTodayDashboard(today, data, emptyList(), null, {}, {}, { recoveryOpened = true }, {})
            }
        } }
        compose.onNodeWithTag("sport_today_lighter_week").assertExists()
        compose.onNodeWithTag("sport_today_lighter_week_details").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(true, recoveryOpened); assertEquals(listOf(plan), data.plans) }
    }
    @Test fun automaticReadinessNeverShowsManualCheckinControls() {
        val today = LocalDate.parse("2026-12-26")
        val data = SportsData(daily = listOf(ActivityDay(today.minusDays(1).toString(), sleepMinutes = 480)))
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) { RecoveryCard(data, today) }
        } }
        compose.onNodeWithTag("sport_readiness").assertExists()
        compose.onNodeWithText("Brak snu dziś", substring = true).assertExists()
        compose.onNodeWithTag("save_recovery").assertDoesNotExist()
        compose.onNodeWithText("Dodaj / popraw samopoczucie +").assertDoesNotExist()
    }

    @Test fun readinessDetailsSeparateConfirmedStrengthFromSupplementaryWatchActivity() {
        val today = LocalDate.now()
        val zone = java.time.ZoneId.systemDefault()
        val strength = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        val calisthenics = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_CALISTHENICS
        fun watch(days: Long, title: String, type: Int): SportSession {
            val start = today.minusDays(days).atTime(10, 0).atZone(zone).toInstant()
            return SportSession("id-$days", title, start.toString(), start.plusSeconds(1800).toString(),
                "Zegarek", activityType = type)
        }
        val data = SportsData(history = listOf(watch(3, "PUSH", strength), watch(2, "LEGS", strength),
            watch(1, "Brzuch i tułów", calisthenics)),
            daily = listOf(ActivityDay(today.toString(), sleepMinutes = 510, readAt = System.currentTimeMillis())),
            updated = System.currentTimeMillis())
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) { RecoveryCard(data, today) }
        } }
        compose.onNodeWithTag("readiness_recommendation").assertTextEquals("Ograniczone dane")
        compose.onNodeWithTag("readiness_details").performScrollTo().performClick()
        compose.onNodeWithText("potwierdzone dni treningu siłowego: 2/3", substring = true).assertExists()
        compose.onNodeWithText("dodatkowa / niejednoznaczna sesja – Brzuch i tułów (Zegarek)", substring = true).assertExists()
        compose.onNodeWithText("Potwierdzono trening siłowy w każdym z 3 poprzednich dni.", substring = true).assertDoesNotExist()
        compose.onNodeWithTag("readiness_details").performScrollTo().performClick()
        compose.onNodeWithText("potwierdzone dni treningu siłowego: 2/3", substring = true).assertDoesNotExist()
    }
}
