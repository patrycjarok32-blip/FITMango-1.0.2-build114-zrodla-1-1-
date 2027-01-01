package com.example

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.core.app.ApplicationProvider
import com.example.sleep.*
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
class MangoNightNarrationUiTest {
    @get:Rule val compose = createComposeRule()
    @Test fun recoveryNightModeAndLibraryRequireExplicitTapsAndKeepControl() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val starts = mutableListOf<android.content.Intent>()
        fun fakeContext(base: Context) = object : android.content.ContextWrapper(base) {
            override fun startForegroundService(service: android.content.Intent?): android.content.ComponentName {
                val intent = requireNotNull(service)
                starts.add(intent)
                return requireNotNull(intent.component)
            }
            override fun stopService(name: android.content.Intent?): Boolean = true
        }
        val context = fakeContext(app)
        val old = MangoSleepPreferences.preset(context)
        val favorite = MangoSleepPreset(MangoRelaxScene.OCEAN.mix, 45, 5)
        MangoSleepPreferences.savePreset(context, favorite)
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
            assertTrue(starts.isEmpty())
            compose.onNodeWithTag("mango_goodnight").performScrollTo().performClick()
            compose.onNodeWithTag("mango_night_screen").assertExists()
            compose.runOnIdle {
                assertEquals(favorite, MangoSleepPlayback.session.value?.preset)
                assertEquals(1, starts.size)
            }
            compose.onNodeWithTag("mango_night_pause").performClick()
            compose.runOnIdle { assertFalse(requireNotNull(MangoSleepPlayback.session.value).running) }
            compose.onNodeWithTag("mango_night_stop").performClick()
            compose.onNodeWithTag("mango_night_screen").assertDoesNotExist()
            compose.onNodeWithTag("mango_awakening_duration_15").performScrollTo().performClick()
            compose.onNodeWithTag("mango_night_awakening").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(MangoNightSupport.awakening(15), MangoSleepPlayback.session.value?.preset)
                assertEquals(2, starts.size)
            }
            compose.onNodeWithTag("mango_night_stop").performClick()
            compose.onNodeWithTag("mango_narration_expand").performScrollTo().performClick()
            compose.onNodeWithTag("mango_narration_category_STORY").performScrollTo().performClick()
            compose.onNodeWithTag("mango_narration_select_GARDEN").performScrollTo().performClick()
            compose.onNodeWithTag("mango_narration_read").performScrollTo().performClick()
            compose.onNodeWithTag("mango_narration_text").assertExists()
            assertEquals(2, starts.size)
            compose.onNodeWithTag("mango_narration_play").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(MangoNarration.GARDEN, MangoNarrationPlayback.session.value?.narration)
                assertEquals(3, starts.size)
                assertNull(MangoSleepPlayback.session.value)
            }
            compose.onNodeWithTag("mango_narration_stop").performScrollTo().performClick()
            assertNull(MangoNarrationPlayback.session.value)
            assertEquals(favorite, MangoSleepPreferences.preset(context))
        } finally {
            MangoSleepPlayback.stop(context)
            MangoNarrationPlayback.stop(context)
            MangoSleepPreferences.savePreset(context, old)
        }
    }

    @Test fun expandedLibraryOffersTwentySessionsWithoutShowingEveryTitleOrStartingAudio() {
        compose.setContent { MojaDietaAiTheme {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                RecoveryCard(SportsData(), LocalDate.now())
            }
        } }
        compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_source_OFFLINE").performScrollTo().performClick()
        compose.onNodeWithText("Po polsku • 20 sesji").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_narration_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_category_MIND").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_category_count").assertTextContains("5 narracji", substring = true)
        compose.onNodeWithTag("mango_narration_select_NIGHT_RETURN").assertDoesNotExist()
        compose.onNodeWithTag("mango_narration_more").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_select_NIGHT_RETURN").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_read").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_text").assertExists()
        assertNull(MangoNarrationPlayback.session.value)
        compose.onNodeWithTag("mango_narration_more").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_select_NIGHT_RETURN").assertExists()
        compose.onNodeWithTag("mango_narration_select_UNFINISHED").assertDoesNotExist()
        compose.onNodeWithTag("mango_narration_category_VISUALIZATION").performScrollTo().performClick()
        compose.onNodeWithTag("mango_narration_category_count").assertTextContains("4 narracje", substring = true)
        compose.onNodeWithTag("mango_narration_text").assertDoesNotExist()
        assertNull(MangoNarrationPlayback.session.value)
    }
}
