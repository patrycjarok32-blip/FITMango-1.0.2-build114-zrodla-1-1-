package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.ui.platform.LocalContext
import com.example.sleep.MangoRelaxScene
import com.example.sleep.MangoSleepAudioService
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
        compose.onNodeWithTag("mango_relax_source_OFFLINE").performScrollTo().performClick()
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
    @Test fun relaxationScenesAndSilentBreathingUseExplicitActionsAndKeepFavorite() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val starts = mutableListOf<android.content.Intent>()
        fun fakeContext(base: Context) = object : android.content.ContextWrapper(base) {
            override fun startForegroundService(service: android.content.Intent?): android.content.ComponentName {
                starts.add(requireNotNull(service))
                return android.content.ComponentName(app, MangoSleepAudioService::class.java)
            }
            override fun stopService(name: android.content.Intent?): Boolean = true
        }
        val context = fakeContext(app)
        val favorite = MangoSleepPreferences.preset(context)
        try {
            compose.setContent {
                val activityContext = LocalContext.current
                val owner = requireNotNull(LocalActivityResultRegistryOwner.current)
                val wrapped = remember(activityContext) { fakeContext(activityContext) }
                CompositionLocalProvider(LocalContext provides wrapped,
                    LocalActivityResultRegistryOwner provides owner) { MojaDietaAiTheme {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        RecoveryCard(SportsData(), LocalDate.now())
                    }
                } }
            }
            compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_source_OFFLINE").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_scene_RAIN").performScrollTo().assertExists()
            compose.onNodeWithTag("mango_relax_scene_DEEP").assertDoesNotExist()
            compose.onNodeWithTag("mango_relax_more_scenes").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_scene_DEEP").performScrollTo().assertExists()
            assertTrue(starts.isEmpty())
            compose.onNodeWithTag("mango_relax_timer_15").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_scene_DEEP").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(1, starts.size)
                assertEquals(MangoRelaxScene.DEEP.mix, MangoSleepPlayback.session.value?.preset?.mix)
                assertEquals(15, MangoSleepPlayback.session.value?.preset?.timerMinutes)
            }
            compose.onNodeWithTag("mango_relax_scene_OCEAN").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(1, starts.size)
                assertEquals(MangoRelaxScene.OCEAN.mix, MangoSleepPlayback.session.value?.preset?.mix)
            }
            compose.onNodeWithTag("mango_sleep_stop").performScrollTo().performClick()
            compose.onNodeWithTag("mango_sleep_mixer").performScrollTo().performClick()
            compose.onNodeWithTag("mango_sleep_mix_BROWN").performScrollTo().assertExists()
            compose.onNodeWithTag("mango_sleep_save_mix").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(MangoRelaxScene.OCEAN.mix, MangoSleepPreferences.preset(context).mix) }
            compose.onNodeWithTag("mango_sleep_mixer").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_visual_start").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_breath_visual").performScrollTo().assertExists()
            compose.runOnIdle {
                assertEquals(1, starts.size)
                assertNull(MangoSleepPlayback.session.value)
            }
            compose.onNodeWithTag("mango_relax_visual_stop").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_breath_visual").assertDoesNotExist()
        } finally {
            MangoSleepPlayback.stop(context)
            MangoSleepPreferences.savePreset(context, favorite)
        }
    }
}
