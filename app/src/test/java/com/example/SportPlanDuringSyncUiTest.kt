package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.ui.screens.SportsScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import kotlinx.coroutines.CompletableDeferred
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class SportPlanDuringSyncUiTest {
    @get:Rule val compose = createComposeRule()

    // IO returns to Android's paused main looper; advancing only the Compose
    // animation clock doesn't guarantee that a ViewModel continuation executes.
    private fun awaitState(description: String, ready: () -> Boolean) {
        val deadline = System.nanoTime() + 15_000_000_000L
        while (!ready() && System.nanoTime() < deadline) {
            Shadows.shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
        }
        assertTrue(description, ready())
    }

    @Test fun planAndSessionOpenAndLocalSaveSurvivesWhileWatchReadIsSuspended() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val store = ViewModelStore()
        val provider = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))
        val diet = provider[DietaViewModel::class.java]
        val today = LocalDate.parse(diet.currentDate.value)
        val tomorrow = today.plusDays(1)
        val plan = SportPlan(tomorrow.toString(), "PULL test", false,
            listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "next")
        SportsSupport.write(app, SportsData(plans = listOf(plan)))
        val sports = provider[SportsViewModel::class.java]
        val release = CompletableDeferred<Unit>()
        val yesterday = today.minusDays(1)
        val start = yesterday.atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant()
        val record = SportSession("watch-test", "Spacer", start.toString(),
            start.plusSeconds(1800).toString(), "Health Connect")
        try {
            sports.refreshWithReaders(
                readWorkouts = { release.await(); listOf(record) },
                readDays = { listOf(ActivityDay(today.toString(), steps = 293)) }
            )
            compose.setContent { MojaDietaAiTheme { SportsScreen(diet, {}, sports) } }
            awaitState("Local plan did not load") { sports.data.value.plans == listOf(plan) }
            assertTrue(sports.refreshing.value)
            assertFalse(sports.busy.value)
            compose.onNodeWithText("Zobacz plan").assertIsEnabled().performClick()
            compose.onNodeWithTag("sport_compact_week").assertExists()
            // Jump to tomorrow (including the next week if today is Sunday).
            if (today.dayOfWeek.value == 7) compose.onNodeWithTag("sport_week_next").performClick()
            compose.onNodeWithTag("sport_plan_day_$tomorrow").performClick()
            compose.onNodeWithText("PULL test").assertExists()
            compose.onNodeWithTag("sport_toggle_recovery_day").performScrollTo().assertIsEnabled().performClick()
            awaitState("Recovery day did not save during watch read") {
                sports.data.value.plans.any { it.date == tomorrow.toString() && it.rest } && !sports.busy.value
            }
            assertTrue(SportsSupport.read(app).plans.contains(plan))
            compose.onNodeWithTag("sport_recovery_day_note").assertExists()
            compose.onNodeWithText("PULL test").assertExists()
            compose.onNodeWithText("Otwórz dzień").performScrollTo().performClick()
            compose.onNodeWithText("Zaplanowane sesje (1)").assertExists()
            assertTrue(sports.refreshing.value)
            // The existing plan edit path must not silently drop a write during sync.
            val editSaved = java.util.concurrent.atomic.AtomicBoolean(false)
            compose.runOnIdle { sports.plan(today.toString(), "PUSH test", false) { editSaved.set(true) } }
            awaitState("Local save did not finish while watch read was suspended") { !sports.busy.value }
            assertTrue("Local plan save callback missing: ${sports.message.value}", editSaved.get())
            assertTrue("Local saved plan missing from state", sports.data.value.plans.any { it.title == "PUSH test" })
            assertTrue("Local plan must already be on disk during watch read",
                SportsSupport.read(app).plans.any { it.title == "PUSH test" })
            assertTrue(sports.refreshing.value)
            release.complete(Unit)
            awaitState("Health Connect merge did not finish") { !sports.refreshing.value }
            val saved = SportsSupport.read(app)
            assertEquals(setOf("PULL test", "PUSH test"), saved.plans.filterNot { it.rest }.map { it.title }.toSet())
            assertEquals(1, saved.plans.count { it.date == tomorrow.toString() && it.rest })
            assertEquals(listOf(record), saved.history)
            assertEquals(293L, saved.daily.single().steps)
            compose.onNodeWithText("← Wróć do kalendarza").performScrollTo().performClick()
            compose.onNodeWithTag("sport_toggle_recovery_day").performScrollTo().assertIsEnabled().performClick()
            awaitState("Recovery marker did not clear") {
                sports.data.value.plans.none { it.rest } && !sports.busy.value
            }
            val afterUndo = SportsSupport.read(app)
            assertEquals(saved.copy(plans = saved.plans.filterNot { it.rest }), afterUndo)
        } finally {
            release.complete(Unit)
            compose.runOnIdle { store.clear() }
        }
    }
}
