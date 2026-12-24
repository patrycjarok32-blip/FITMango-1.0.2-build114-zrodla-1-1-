package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.components.WeeklyDiaryCoverage
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class DietBreakApprovalUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun historyShowsBreakWithoutApprovalButtons() {
        val d = LocalDate.parse("2026-12-24")
        val ordinary = d.minusDays(1)
        val rows = listOf(
            DiaryCoverageRow(ordinary, null, DiaryCoverageStatus.PENDING),
            DiaryCoverageRow(d, null, DiaryCoverageStatus.PENDING),
        )
        compose.setContent {
            MojaDietaAiTheme {
                WeeklyDiaryCoverage(rows, paused = setOf(d), approvalPaused = true, onReview = {
                    error("No approval during a break")
                })
            }
        }
        compose.onNodeWithText("Sprawdź, które dni się liczą").performClick()
        compose.onNodeWithText("24.12.2026 • Przerwa od diety").assertIsDisplayed()
        compose.onNodeWithText("Zatwierdź 24.12.2026").assertDoesNotExist()
        compose.onNodeWithText("Zatwierdź 23.12.2026").assertDoesNotExist()
    }
}
