package com.example

import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.ui.components.DayApprovalFeedback
import com.example.ui.components.DayClosurePrompt
import com.example.ui.components.LocalReducedMangoMotion
import com.example.ui.components.countApprovedMeals
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.DayClosureReminder
import com.example.viewmodel.HabitDay
import com.example.viewmodel.WeeklyEnergyDiary
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class DayApprovalFeedbackTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 12, 8)
    private val day = HabitDay(today.minusDays(1).toString(), 1600, 100, 150, 45,
        1700, 2000, 400, 2500, listOf("Śniadanie", "Obiad", "Kolacja"), emptyList(), true)

    @Test fun reminderShowsOneSummaryOnlyAfterSaveAndKeepsItWhenReminderDisappears() {
        val result = CompletableDeferred<Boolean>()
        val shown = mutableStateOf<HabitDay?>(day)
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalReducedMangoMotion provides true) {
                    val scope = rememberCoroutineScope()
                    val feedback = remember(scope) {
                        DayApprovalFeedback(scope) {
                            val success = result.await()
                            if (success) shown.value = null
                            success
                        }
                    }
                    DayClosurePrompt(shown.value, feedback)
                }
            }
        }
        compose.onNodeWithTag("confirm_yesterday_food").performClick()
        compose.onNodeWithTag("confirm_yesterday_food").assertIsNotEnabled()
        compose.onNodeWithTag("day_approval_summary").assertDoesNotExist()
        compose.runOnIdle { result.complete(true) }
        compose.onNodeWithTag("yesterday_closure_card").assertDoesNotExist()
        compose.onNodeWithText("Tego dnia zapisałaś 3 posiłki.").assertExists()
        compose.onNodeWithTag("mango_mood_illustration", useUnmergedTree = true).assertExists()
        compose.onNodeWithText("Gotowe").performClick()
        compose.onNodeWithTag("day_approval_summary").assertDoesNotExist()
    }

    @Test fun failedApprovalDoesNotCelebrate() {
        compose.setContent {
            MojaDietaAiTheme {
                val scope = rememberCoroutineScope()
                val feedback = remember(scope) { DayApprovalFeedback(scope) { error("disk") } }
                DayClosurePrompt(day, feedback)
            }
        }
        compose.onNodeWithTag("confirm_yesterday_food").performClick()
        compose.onNodeWithText("Nie udało się zatwierdzić dnia. Spróbuj ponownie.").assertExists()
        compose.onNodeWithTag("day_approval_summary").assertDoesNotExist()
        compose.onNodeWithTag("confirm_yesterday_food").assertIsEnabled()
    }

    @Test fun approvalPersistsAndRepeatedSaveDoesNotCountAsNewApproval() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoHabits", Context.MODE_PRIVATE)
        val old = prefs.getString("weeklyEnergy", null)
        val scope = CoroutineScope(Job())
        try {
            assertTrue(prefs.edit().remove("weeklyEnergy").commit())
            val diary = WeeklyEnergyDiary(context, scope)
            assertTrue(diary.confirmFood(day, today))
            val reopened = WeeklyEnergyDiary(context, scope)
            assertNull(DayClosureReminder.pendingYesterday(today, listOf(day), reopened.confirmations.value))
            assertFalse(reopened.confirmFood(day, today))
        } finally {
            scope.cancel()
            prefs.edit().putString("weeklyEnergy", old).commit()
        }
    }

    @Test fun summaryUsesPolishPluralForms() {
        assertEquals("Tego dnia zapisałaś 1 posiłek.", countApprovedMeals(1))
        assertEquals("Tego dnia zapisałaś 12 posiłków.", countApprovedMeals(12))
        assertEquals("Tego dnia zapisałaś 24 posiłki.", countApprovedMeals(24))
    }
}
