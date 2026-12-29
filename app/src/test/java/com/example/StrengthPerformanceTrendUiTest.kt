package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.SportWellnessCards
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class StrengthPerformanceTrendUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun regenerationShowsRealDeclineAndOptionalLighterWeekInExistingCard() {
        val today = LocalDate.now()
        val rows = listOf(22L to 10, 15L to 10, 8L to 8, 1L to 7).map { (offset, reps) ->
            val day = today.minusDays(offset)
            val start = day.atTime(9, 0).atZone(ZoneId.systemDefault()).toInstant()
            WorkoutSession("row-$offset", day.toString(), "PULL — dom", start.toEpochMilli(),
                (1..3).map { WorkoutEntry("Wiosłowanie", it, reps, 20.0, true) },
                ended = start.plusSeconds(2400).toEpochMilli(), plannedSessionId = "plan-$offset")
        }
        val data = SportsData(plans = rows.map { row ->
            SportPlan(row.date, row.title, false, listOf(PlannedExercise("Wiosłowanie", 3, 10)),
                sessionId = row.plannedSessionId)
        }, daily = listOf(ActivityDay(today.toString(), sleepMinutes = 390L,
            readAt = Instant.now().toEpochMilli())))
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                SportWellnessCards(data, today, rows)
            }
        } }
        compose.onNodeWithTag("sport_rest_summary").assertExists()
        compose.onNodeWithText("Wiosłowanie: 30 → 24 → 21 powt.", substring = true).assertExists()
        compose.onNodeWithTag("sport_recovery_lighter_week").assertExists()
        compose.onNodeWithText("Plan pozostaje bez zmian", substring = true).assertExists()
        compose.onNodeWithText("Dodaj / popraw samopoczucie", substring = true).assertDoesNotExist()
    }
}
