package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.GoalReviewCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.GoalNextStep
import com.example.viewmodel.GoalReview
import java.time.LocalDate
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h640dp")
class GoalReviewCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun offersMeasurementsAndExplainsLimitsWithoutChangingPlan() {
        var opened = false
        val report = GoalReview(LocalDate.parse("2026-11-29"), 1, null, null,
            emptyList(), null, null, true, GoalNextStep.ADD_WEIGH_IN)
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GoalReviewCard(Result.success(report), onMeasurements = { opened = true }, onProgress = {})
                }
            }
        }
        compose.onNodeWithTag("goal_review").assertExists()
        compose.onNodeWithText("Trend wagi: jeszcze za mało pomiarów").assertExists()
        compose.onNodeWithText("Otwórz pomiary").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(opened) }
        compose.onNodeWithTag("goal_review_details").performScrollTo().performClick()
        compose.onNodeWithText("Karta nie zmienia kalorii ani planu.").assertExists()
        compose.onNodeWithText("Cykl:", substring = true).assertExists()
    }
}
