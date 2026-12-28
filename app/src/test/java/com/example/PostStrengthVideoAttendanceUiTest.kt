package com.example

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.example.ui.components.PostStrengthTreadmillCard
import com.example.ui.components.PostStrengthVideoActions
import com.example.ui.components.PostStrengthVideoAttendanceList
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
@Config(sdk = [33], qualifiers = "w360dp-h900dp")
class PostStrengthVideoAttendanceUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun realCardRequiresSuccessfulLaunchAndOneTapConfirmationAndHistorySurvivesReopen() {
        val today = LocalDate.now()
        val now = System.currentTimeMillis()
        val workout = WorkoutSession("strength", today.toString(), "PULL", now - 3600_000,
            listOf(WorkoutEntry("Wiosłowanie", 1, 10, 20.0, true)), ended = now - 60_000, effort = 4)
        var data by mutableStateOf(SportsData())
        var failLaunch = true
        var opened = 0
        var showOriginal by mutableStateOf(true)
        val callbacks = PostStrengthVideoActions(
            onOpened = { id, filmId, title ->
                opened++
                data = PostStrengthVideoAttendanceSupport.opened(data, id, filmId, title, now, "video")
            },
            onConfirmed = { data = PostStrengthVideoAttendanceSupport.confirm(data, it, now + 1) },
            onCancel = { data = PostStrengthVideoAttendanceSupport.cancel(data, it) },
            onLink = { _, _ -> }, onUnlink = {}
        )
        compose.setContent {
            MojaDietaAiTheme {
                CompositionLocalProvider(LocalUriHandler provides object : UriHandler {
                    override fun openUri(uri: String) { if (failLaunch) error("No installed handler") }
                }) {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        if (showOriginal) PostStrengthTreadmillCard(workout, listOf(workout),
                            sportsData = data, videoActions = callbacks)
                        else PostStrengthVideoAttendanceList(data, listOf(workout), today, false, callbacks)
                    }
                }
            }
        }
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(0, opened); assertTrue(data.postStrengthVideos.isEmpty()); failLaunch = false }
        compose.onNodeWithTag("post_strength_treadmill_video_open").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_video_confirm").assertExists()
        compose.runOnIdle {
            assertEquals(1, opened)
            assertFalse(data.postStrengthVideos.single().completed)
            // Same serialized data when the original strength screen is no longer available.
            data = SportsSupport.decode(SportsSupport.encode(data))
            showOriginal = false
        }
        compose.onNodeWithTag("post_strength_video_confirm").performScrollTo().performClick()
        compose.onNodeWithTag("post_strength_video_link").assertExists()
        compose.runOnIdle { assertTrue(data.postStrengthVideos.single().completed); assertTrue(data.history.isEmpty()) }
    }
}
