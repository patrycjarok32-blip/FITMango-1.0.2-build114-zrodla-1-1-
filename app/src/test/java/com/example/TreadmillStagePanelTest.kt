package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.TreadmillStagePanel
import com.example.ui.components.treadmillBands
import com.example.ui.components.treadmillBandIndex
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.InstagramTreadmillImport
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class TreadmillStagePanelTest {
    @get:Rule val compose = createComposeRule()

    private val plan = InstagramTreadmillImport.Scheme(listOf(
        InstagramTreadmillImport.Stage(1, 5, InstagramTreadmillImport.Range(0.0, 3.0), InstagramTreadmillImport.Range(3.5, 4.0)),
        InstagramTreadmillImport.Stage(6, 25, InstagramTreadmillImport.Range(8.0, 10.0), InstagramTreadmillImport.Range(4.0, 4.5)),
        InstagramTreadmillImport.Stage(26, 30, InstagramTreadmillImport.Range(0.0, 3.0), InstagramTreadmillImport.Range(3.0, 3.5))
    ), 30, null).timerPlan(3, 4.5)

    @Test fun bandsFollowRealDurationsAndCappedIncline() {
        val bands = treadmillBands(plan)
        assertEquals(listOf(0L, 300_000L, 1_500_000L), bands.map { it.from })
        assertEquals(listOf(300_000L, 1_500_000L, 1_800_000L), bands.map { it.to })
        assertEquals(listOf(0, 3, 0), bands.map { it.incline })
        assertEquals(0, treadmillBandIndex(bands, 299_999L))
        assertEquals(1, treadmillBandIndex(bands, 300_000L))
        assertEquals(2, treadmillBandIndex(bands, 1_500_000L))
        assertEquals(-1, treadmillBandIndex(bands, 1_800_000L))
    }

    @Test fun activeAndNextSettingsAdvanceByStageAndDoNotShowUncappedSource() {
        val elapsed = mutableLongStateOf(299_000L)
        compose.setContent {
            MojaDietaAiTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TreadmillStagePanel(plan, elapsed.longValue, true)
                }
            }
        }
        compose.onNodeWithTag("post_strength_treadmill_progress").assertExists()
        compose.onNodeWithTag("treadmill_stage_countdown").assertTextEquals("0:01")
        compose.onNodeWithTag("treadmill_now_incline").assertTextEquals("0%")
        compose.onNodeWithTag("treadmill_next_incline").assertTextEquals("3%")
        compose.runOnIdle { elapsed.longValue = 300_000L }
        compose.onNodeWithTag("treadmill_now_incline").assertTextEquals("3%")
        compose.onNodeWithTag("treadmill_next_incline").assertTextEquals("0%")
        compose.onNodeWithTag("post_strength_treadmill_change").assertExists()
        compose.runOnIdle { elapsed.longValue = 1_500_000L }
        compose.onNodeWithTag("post_strength_treadmill_next").assertDoesNotExist()
        compose.onNodeWithTag("treadmill_now_incline").assertTextEquals("0%")
    }
}