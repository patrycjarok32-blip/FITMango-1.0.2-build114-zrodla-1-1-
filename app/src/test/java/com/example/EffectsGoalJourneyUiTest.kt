package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.UserProfileEntity
import com.example.ui.components.EffectsActionCard
import com.example.ui.components.EffectsGoalJourney
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class EffectsGoalJourneyUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.parse("2026-08-01")
    @Test fun setGoalInExistingEffectsCardAndOnlyExplicitTapSaves() {
        val profile = UserProfileEntity(age = 44, heightCm = 168f)
        val report = EffectsActionSupport.Result(EffectsActionSupport.Finding.NEW_STAGE, "Zbieraj dane", "Nowy etap", null, null, null)
        val j = EffectsGoalJourneySupport.build(report, EffectsSettings(), profile, today)
        var saved: Double? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    EffectsActionCard(report, goalJourney = {
                        EffectsGoalJourney(j, profile, false, { saved = it }, {}, {})
                    })
                }
            }
        }
        compose.onNodeWithTag("effects_weekly_guidance").assertExists()
        compose.onNodeWithTag("effects_target_input").assertDoesNotExist()
        compose.onNodeWithTag("effects_target_edit").performScrollTo().performClick()
        compose.onNodeWithTag("effects_target_input").performScrollTo().performTextInput("50")
        compose.onNodeWithTag("effects_target_save").assertIsNotEnabled()
        compose.onNodeWithTag("effects_target_input").performTextReplacement("56")
        compose.onNodeWithTag("effects_target_save").assertIsEnabled()
        assertNull(saved)
        compose.onNodeWithTag("effects_target_save").performScrollTo().performClick()
        assertEquals(56.0, saved!!, .001)
        compose.onNodeWithTag("effects_review_save").assertDoesNotExist()
    }
}
