package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.PersonalizedTrainingPlannerCard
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
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class PersonalizedTrainingPlannerUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun chooseEquipmentPreviewEditAndSaveOnlyOnConfirmation() {
        val day = LocalDate.parse("2026-12-26")
        var saved: SportsData? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PersonalizedTrainingPlannerCard(day, SportsData(), emptyList(), false) { plans, done ->
                        saved = PersonalizedTrainingPlanner.apply(SportsData(), emptyList(), plans, day)
                        done()
                    }
                }
            }
        }
        compose.onNodeWithTag("mango_personal_gear_DUMBBELLS").performScrollTo().performClick()
        compose.onNodeWithTag("mango_personal_gear_DUMBBELLS").assertIsSelected()
        compose.onNodeWithTag("mango_personal_days_2").performScrollTo().performClick()
        compose.onNodeWithTag("mango_personal_days_2").assertIsSelected()
        compose.onNodeWithTag("mango_personal_minutes_20").performScrollTo().performClick()
        compose.onNodeWithTag("mango_personal_minutes_20").assertIsSelected()
        compose.onNodeWithTag("mango_personal_preview").performScrollTo().performClick()
        compose.onNodeWithTag("planned_set_add_personal_0_0").performScrollTo().performClick()
        compose.onNodeWithTag("planned_set_count_personal_0_0").assertTextEquals("3")
        compose.runOnIdle { assertNull(saved) }
        compose.onNodeWithTag("mango_personal_save").performScrollTo().performClick()
        compose.runOnIdle {
            val plans = requireNotNull(saved).plans
            assertEquals(2, plans.size)
            assertEquals(3, plans.first().exercises.first().sets)
            assertTrue(plans.all { it.exercises.isNotEmpty() && it.targetMinutes == 20 })
            assertTrue(plans.any { it.exercises.any { ex -> ex.name == "Wiosłowanie hantlami" } })
        }
    }
}
