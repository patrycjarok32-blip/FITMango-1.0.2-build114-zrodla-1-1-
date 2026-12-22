package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import com.example.ui.components.ReductionPhaseCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class ReductionPhaseCardUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun startNeedsReviewedGoalAndRetainsHistoryAfterCancel() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        val old = UsabilityPreferences.export(context)
        val today = LocalDate.parse("2027-01-03")
        val pause = DietBreak(today.minusDays(7), today.minusDays(1))
        val store = ReductionPhaseStore(context)
        try {
            prefs.edit().clear().commit()
            runBlocking { DietBreakStore(context).set(pause.start, pause.start, pause.through) }
            compose.setContent {
                MojaDietaAiTheme {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        ReductionPhaseCard(store, listOf(pause), today,
                            UserProfileEntity(goal = "Redukcja", targetCalories = 1900),
                            listOf(WeightLogEntity(date = today.toString(), weightKg = 60f)), emptyList(), {})
                    }
                }
            }
            compose.onNodeWithTag("reduction_phase_start").performScrollTo().performClick()
            compose.onNodeWithTag("reduction_phase_form").assertExists()
            compose.onNodeWithTag("reduction_phase_confirm").performScrollTo().assertIsNotEnabled()
            compose.onNodeWithText("Anuluj").performScrollTo().performClick()
            compose.onNodeWithTag("reduction_phase_form").assertDoesNotExist()
            compose.runOnIdle {
                assertTrue(store.read().isEmpty())
                assertEquals(listOf(pause), DietBreakStore(context).read())
            }
            compose.onNodeWithTag("reduction_phase_start").performScrollTo().performClick()
            compose.onNodeWithTag("reduction_phase_reviewed").performScrollTo().performClick()
            compose.onNodeWithTag("reduction_phase_confirm").performScrollTo().assertIsEnabled().performClick()
            compose.waitUntil(10000) { store.read().size == 1 }
            compose.waitUntil(10000) { compose.onAllNodesWithTag("reduction_phase_form").fetchSemanticsNodes().isEmpty() }
            compose.runOnIdle {
                assertEquals(1900, store.read().single().calories)
                assertEquals(60.0, store.read().single().weight, 0.001)
                assertEquals(listOf(pause), DietBreakStore(context).read())
            }
        } finally { UsabilityPreferences.restore(context, old) }
    }
}
