package com.example

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.data.BodyMeasurementEntity
import com.example.ui.screens.measurementDiary
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.MeasurementHistorySupport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], qualifiers = "w360dp-h800dp")
class MeasurementDiaryUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun highlightsLatestOnceAndKeepsDeleteBehindMenu() {
        val old = BodyMeasurementEntity(id = 41, date = "30.11.2026", weightKg = 61f)
        val latest = BodyMeasurementEntity(id = 42, date = "2026-12-07", weightKg = 62f, source = "HEALTH_CONNECT")
        var requestedDeletion: Long? = null
        compose.setContent {
            MojaDietaAiTheme {
                LazyColumn {
                    measurementDiary(MeasurementHistorySupport.newestFirst(listOf(old, latest)), deleting = false) {
                        requestedDeletion = it.id
                    }
                }
            }
        }
        compose.onNodeWithTag("measurement_latest").assertExists()
        compose.onAllNodesWithText("62.0 kg").assertCountEquals(1)
        compose.onNodeWithTag("measurement_item_41").assertExists()
        compose.onNodeWithText("Health Connect").assertExists()
        compose.onNodeWithTag("delete_measurement_41").assertDoesNotExist()
        compose.onNodeWithTag("measurement_menu_41").performClick()
        compose.runOnIdle { assertNull(requestedDeletion) }
        compose.onNodeWithTag("delete_measurement_41").performClick()
        compose.runOnIdle { assertEquals(41L, requestedDeletion) }
    }

    @Test fun doesNotLabelAnInvalidDateAsLatest() {
        val invalid = BodyMeasurementEntity(id = 51, date = "31.11.2026", weightKg = 62f)
        compose.setContent {
            MojaDietaAiTheme {
                LazyColumn {
                    measurementDiary(MeasurementHistorySupport.newestFirst(listOf(invalid)), deleting = false) {}
                }
            }
        }
        compose.onNodeWithTag("measurement_latest").assertDoesNotExist()
        compose.onNodeWithTag("measurement_item_51").assertExists()
    }
}
