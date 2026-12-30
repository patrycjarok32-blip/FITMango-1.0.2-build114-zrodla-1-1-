package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.sleep.MangoSleepPlayback
import com.example.ui.components.RecoveryCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.ActivityDay
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportsData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangoSleepInsightsUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun recoveryShowsOneEveningInsightAndExpandsWatchComparisonOnDemand() {
        val today = LocalDate.now()
        val zone = ZoneId.systemDefault()
        val nights = (1L..6L).map { ago ->
            val day = today.minusDays(ago)
            ActivityDay(day.toString(), sleepMinutes = if (ago <= 3) 420 else 450,
                sleepStartMillis = day.atTime(0, 20).atZone(zone).toInstant().toEpochMilli(),
                sleepEndMillis = day.atTime(8, 0).atZone(zone).toInstant().toEpochMilli())
        }
        val history = nights.take(3).mapIndexed { i, n ->
            val end = Instant.ofEpochMilli(n.sleepStartMillis!!).minusSeconds(900)
            SportSession("watch|$i", "Siłowy", end.minusSeconds(3600).toString(), end.toString(), "watch")
        }
        val data = SportsData(daily = nights, history = history)
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                RecoveryCard(data, today)
            }
        } }
        compose.onNodeWithTag("mango_sleep_evening_insight").assertDoesNotExist()
        compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_evening_insight").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_sleep_training_group").assertDoesNotExist()
        compose.onNodeWithTag("mango_relax_watch_details").performScrollTo().performClick()
        compose.waitUntil(timeoutMillis = 8000) {
            compose.onAllNodesWithTag("mango_sleep_report_coverage").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithTag("mango_sleep_report_coverage").performScrollTo()
            .assertTextContains("zapisane noce: 6/14", substring = true)
        compose.onNodeWithTag("mango_sleep_training_group").performScrollTo()
            .assertTextContains("3 nocy • średnio 7 h 0 min", substring = true)
        compose.onNodeWithTag("mango_sleep_no_record_group").performScrollTo()
            .assertTextContains("3 nocy • średnio 7 h 30 min", substring = true)
        compose.onNodeWithTag("mango_relax_watch_details").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_training_group").assertDoesNotExist()
        assertNull(MangoSleepPlayback.session.value)
    }
}
