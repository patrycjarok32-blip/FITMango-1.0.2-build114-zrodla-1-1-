package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.*
import com.example.ui.components.EffectsActionCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class EffectsActionCardUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.parse("2026-08-01")
    private fun readout(paused: Boolean = false): EffectsActionSupport.Result {
        val first = today.minusDays(28)
        val days = (0L..27L).map { HabitDay(first.plusDays(it).toString(), 2000, 110, 190, 65,
            1800, 2000, 400, 2500, listOf("Posiłek"), emptyList()) }
        val approval = days.map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 0.0, "food") }
        val w = (0L..27L step 3).map { WeightLogEntity(date = first.plusDays(it).toString(), weightKg = 65f) }
        val measures = listOf(BodyMeasurementEntity(date = first.toString(), weightKg = 65f, waistCm = 80f),
            BodyMeasurementEntity(date = today.minusDays(1).toString(), weightKg = 65f, waistCm = 80f))
        return EffectsActionSupport.build(today, w, measures, days, approval, UserProfileEntity(goal = "Redukcja"),
            SportsData(), emptyList(), EffectsSettings(), if (paused) listOf(DietBreak(today, today.plusDays(3))) else emptyList(),
            emptyList(), now = Instant.parse("2026-08-01T12:00:00Z"), zone = ZoneId.of("UTC"))
    }
    @Test fun recommendationAndTdeeVisibleBeforeDetailsAndAuditCollapses() {
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) { EffectsActionCard(readout()) }
            }
        }
        compose.onNodeWithTag("effects_weekly_guidance").assertExists()
        compose.onNodeWithTag("effects_action").assertTextContains("dietetykiem", substring = true)
        compose.onNodeWithTag("effects_adaptive_tdee").assertTextEquals("TDEE: ok. 2000 kcal/dzień (szacunek)")
        compose.onNodeWithTag("effects_food_audit").assertDoesNotExist()
        compose.onNodeWithTag("effects_action_details").performScrollTo().performClick()
        compose.onNodeWithTag("effects_food_audit").assertTextContains("Zatwierdzone: 28/28", substring = true)
        compose.onNodeWithTag("effects_action_details").performScrollTo().performClick()
        compose.onNodeWithTag("effects_food_audit").assertDoesNotExist()
    }
    @Test fun activeBreakShowsNoDietAnalysisOrPromptToApprove() {
        compose.setContent { MojaDietaAiTheme { EffectsActionCard(readout(paused = true)) } }
        compose.onNodeWithTag("effects_action").assertTextEquals("Przerwa od diety")
        compose.onNodeWithTag("effects_adaptive_tdee").assertDoesNotExist()
        compose.onNodeWithTag("effects_action_details").assertDoesNotExist()
        compose.onNodeWithTag("effects_food_audit").assertDoesNotExist()
    }
}
