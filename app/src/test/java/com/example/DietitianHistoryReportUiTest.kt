package com.example

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.DietitianExportControl
import com.example.ui.components.DietitianExportPreview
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
class DietitianHistoryReportUiTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.parse("2026-08-01")

    @Test fun entryPointOpensOnlyPreviewBeforeExplicitExport() {
        compose.setContent {
            MojaDietaAiTheme {
                DietitianExportControl(today, 14, emptyList(), emptyList(), emptyList(), emptyList(),
                    SportsData(), emptyList(), emptyList(), emptyList(), EffectsSettings())
            }
        }
        compose.onNodeWithTag("dietitian_report_open").assertTextContains("14 dni", substring = true)
        compose.onNodeWithTag("dietitian_report_preview").assertDoesNotExist()
        compose.onNodeWithTag("dietitian_report_save").assertDoesNotExist()
        compose.onNodeWithTag("dietitian_report_open").performClick()
        compose.waitUntil(10_000) {
            compose.onAllNodesWithTag("dietitian_report_preview").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("dietitian_report_preview").assertTextContains("brak zapisu", substring = true)
        compose.onNodeWithTag("dietitian_report_save").assertHasClickAction()
        compose.onNodeWithTag("dietitian_report_share").assertHasClickAction()
        compose.onNodeWithText("Zamknij").performClick()
        compose.onNodeWithTag("dietitian_report_preview").assertDoesNotExist()
    }

    @Test fun previewNeverCallsExportUnlessButtonsAreClicked() {
        var saved = 0
        var shared = 0
        val report = DietitianHistoryReport(today.minusDays(14), today.minusDays(1), "Prywatny podgląd")
        compose.setContent {
            MojaDietaAiTheme {
                DietitianExportPreview(report, false, null, {}, { saved++ }, { shared++ })
            }
        }
        compose.onNodeWithTag("dietitian_report_preview").assertTextEquals("Prywatny podgląd")
        compose.runOnIdle { assertEquals(0, saved); assertEquals(0, shared) }
        compose.onNodeWithTag("dietitian_report_save").performClick()
        compose.runOnIdle { assertEquals(1, saved); assertEquals(0, shared) }
        compose.onNodeWithTag("dietitian_report_share").performClick()
        compose.runOnIdle { assertEquals(1, saved); assertEquals(1, shared) }
    }
}
