package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.EffectsCalorieAuditDetails
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.EffectsCalorieAuditSupport
import com.example.viewmodel.EffectsCalorieAuditSupport.Issue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class EffectsCalorieAuditUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun issuesAreCollapsedAndExactSavedDateCanBeOpened() {
        val day = LocalDate.parse("2026-08-01")
        val report = EffectsCalorieAuditSupport.Result(day.minusDays(20), day, 21,
            listOf(EffectsCalorieAuditSupport.DayIssue(day, setOf(Issue.ESTIMATED_PLATE), listOf("Obiad – szacunek wagi porcji"))),
            EffectsCalorieAuditSupport.Comparison(20, 1850.0, 1800.0))
        var selected: LocalDate? = null
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    EffectsCalorieAuditDetails(report) { selected = it }
                }
            }
        }
        compose.onNodeWithTag("effects_calorie_audit_comparison").assertTextContains("różnica +50 kcal/dzień", substring = true)
        compose.onNodeWithTag("effects_calorie_audit_day_$day").assertDoesNotExist()
        compose.onNodeWithTag("effects_calorie_audit_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("effects_calorie_audit_day_$day").assertExists()
        compose.onNodeWithText("01.08.2026").performScrollTo().performClick()
        compose.runOnIdle { org.junit.Assert.assertEquals(day, selected) }
        compose.onNodeWithTag("effects_calorie_audit_toggle").performScrollTo().performClick()
        compose.onNodeWithTag("effects_calorie_audit_day_$day").assertDoesNotExist()
    }
}
