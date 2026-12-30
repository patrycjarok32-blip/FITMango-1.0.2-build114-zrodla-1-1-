package com.example

import android.app.Application
import android.os.Looper
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.core.app.ApplicationProvider
import com.example.data.BodyMeasurementEntity
import com.example.data.WeightLogEntity
import com.example.ui.components.UnifiedProgressCard
import com.example.ui.screens.SportsScreen
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.*
import java.time.Instant
import java.time.LocalDate
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w390dp-h900dp")
class UnifiedSportProgressUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun switchMetricsAndReadRealDatedPointsWithoutInventingMissingMeasurement() {
        val today = LocalDate.of(2026, 12, 28)
        val old = today.minusDays(6)
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                UnifiedProgressCard(
                    listOf(WeightLogEntity(1, old.toString(), 60f), WeightLogEntity(2, today.toString(), 61f)),
                    listOf(BodyMeasurementEntity(1, old.toString(), 60f, waistCm = 72f),
                        BodyMeasurementEntity(2, today.toString(), 61f, waistCm = 0f)),
                    emptyList(), emptyList(), today)
            }
        } }
        compose.onNodeWithTag("unified_progress_selected").assertTextContains("61 kg", substring = true)
        compose.onNodeWithTag("unified_progress_previous").performScrollTo().performClick()
        compose.onNodeWithTag("unified_progress_selected").assertTextContains("60 kg", substring = true)
        compose.onNodeWithTag("unified_progress_source").assertTextEquals("Dziennik wagi")
        compose.onNodeWithTag("unified_progress_metric").performScrollTo().performClick()
        compose.onNodeWithTag("unified_metric_WAIST").performClick()
        compose.onNodeWithTag("unified_progress_selected").assertTextContains("72 cm", substring = true)
        compose.onNodeWithTag("unified_progress_selected").assertTextContains("22.12.2026", substring = true)
        compose.onNodeWithTag("unified_progress_previous").assertIsNotEnabled()
        compose.onNodeWithTag("unified_progress_metric").performScrollTo().performClick()
        compose.onNodeWithTag("unified_metric_VOLUME").performScrollTo().performClick()
        compose.onNodeWithTag("unified_progress_empty").assertExists()
        compose.onNodeWithTag("unified_progress_plot").assertDoesNotExist()
    }

    @Test fun existingPostepyTabOpensUnifiedChartAndStillHasStrengthDetails() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        app.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val store = ViewModelStore()
        val provider = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))
        val diet = provider[DietaViewModel::class.java]
        val today = LocalDate.parse(diet.currentDate.value)
        val data = SportsData(sets = listOf(SportSet("set-a", today.minusDays(1).toString(), "Goblet squat", 8, 12.0,
            Instant.now().minusSeconds(86400).toEpochMilli())))
        SportsSupport.write(app, data)
        val sports = provider[SportsViewModel::class.java]
        try {
            compose.setContent { MojaDietaAiTheme { SportsScreen(diet, {}, sports) } }
            compose.waitUntil(15_000) {
                Shadows.shadowOf(Looper.getMainLooper()).idle()
                sports.data.value.sets.any { it.id == "set-a" }
            }
            compose.onNodeWithText("Postępy").performClick()
            compose.onNodeWithTag("sport_sections_list").performScrollToNode(hasTestTag("unified_sport_progress"))
            compose.onNodeWithTag("unified_progress_metric").performClick()
            compose.onNodeWithTag("unified_metric_STRENGTH").performScrollTo().performClick()
            compose.onNodeWithTag("unified_progress_selected").assertTextContains("12 kg", substring = true)
            compose.onNodeWithTag("unified_progress_exercise").assertTextContains("Goblet squat", substring = true)
            compose.onNodeWithTag("sport_sections_list").performScrollToNode(hasTestTag("strength_progress_card"))
            compose.onNodeWithTag("strength_progress_details").assertExists()
            compose.onNodeWithTag("sport_sections_list").performScrollToNode(hasTestTag("sport_body_progress"))
            compose.onNodeWithTag("sport_body_progress").performClick()
            compose.onNodeWithTag("body_progress_screen").assertExists()
            compose.onNodeWithTag("unified_sport_progress").assertDoesNotExist()
            compose.onNodeWithTag("body_progress_back").performClick()
            compose.onNodeWithTag("sport_sections_list").performScrollToNode(hasTestTag("unified_sport_progress"))
            compose.onNodeWithTag("unified_sport_progress").assertExists()
        } finally { compose.runOnIdle { store.clear() } }
    }
}
