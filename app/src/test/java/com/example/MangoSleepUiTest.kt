package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.sleep.MangoSleepPreferences
import com.example.sleep.MangoSleepPlayback
import com.example.ui.components.RecoveryCard
import com.example.ui.theme.MojaDietaAiTheme
import com.example.viewmodel.SportsData
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w390dp-h1000dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangoSleepUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun recoveryExpanderSavesRoutineAndShowsMixerWithoutAutoplay() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                RecoveryCard(SportsData(), LocalDate.now())
            }
        } }
        compose.onNodeWithTag("mango_sleep_night").assertDoesNotExist()
        compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_night").assertExists()
        compose.onNodeWithTag("mango_sleep_settings").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_bed").performScrollTo().performTextReplacement("00:20")
        compose.onNodeWithTag("mango_sleep_wake").performScrollTo().performTextReplacement("08:20")
        compose.onNodeWithTag("mango_sleep_save").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals("00:20", MangoSleepPreferences.read(context).bedtime)
            assertEquals("08:20", MangoSleepPreferences.read(context).wakeTime)
            assertFalse(MangoSleepPreferences.read(context).reminderEnabled)
            assertNull(MangoSleepPlayback.session.value)
        }
        compose.onNodeWithTag("mango_sleep_mixer").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_mix_RAIN").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_sleep_mix_WHITE").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_sleep_breath").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_sleep_stop").assertDoesNotExist()
        compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_sleep_night").assertDoesNotExist()
        assertNull(MangoSleepPlayback.session.value)
    }
}
