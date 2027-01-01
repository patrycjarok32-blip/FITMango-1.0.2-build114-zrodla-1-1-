package com.example

import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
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
class MangoRelaxYoutubeUiTest {
    @get:Rule val compose = createComposeRule()

    @Test fun onlineSourcesAreFirstAndCompactWhileBrowsingNeverStartsPlayback() {
        val opens = mutableListOf<Intent>()
        compose.setContent {
            val activity = LocalContext.current
            val owner = requireNotNull(LocalActivityResultRegistryOwner.current)
            val wrapped = remember(activity) {
                object : ContextWrapper(activity) {
                    override fun startActivity(intent: Intent?) { opens.add(requireNotNull(intent)) }
                }
            }
            CompositionLocalProvider(LocalContext provides wrapped,
                LocalActivityResultRegistryOwner provides owner) { MojaDietaAiTheme {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                    RecoveryCard(SportsData(), LocalDate.now())
                }
            } }
        }
        compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_direct_wake_video").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_relax_direct_calm_video").assertExists()
        compose.onNodeWithTag("mango_relax_youtube_evening").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_relax_youtube_muscles").assertDoesNotExist()
        compose.onNodeWithTag("mango_goodnight").assertDoesNotExist()
        compose.onNodeWithTag("mango_relax_youtube_more").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_youtube_muscles").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_relax_source_STORY").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_direct_wolne_lektury").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_relax_direct_wake_video").assertDoesNotExist()
        compose.onNodeWithTag("mango_relax_youtube_bedtime").performScrollTo().assertExists()
        compose.onNodeWithTag("mango_relax_youtube_audiobook").assertDoesNotExist()
        compose.onNodeWithTag("mango_relax_source_NATURE").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_youtube_fire").performScrollTo().assertExists()
        compose.runOnIdle {
            assertTrue(opens.isEmpty())
            assertNull(MangoSleepPlayback.session.value)
            assertNull(MangoNarrationPlayback.session.value)
        }
        compose.onNodeWithTag("mango_relax_youtube_fire").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(1, opens.size)
            assertEquals(Intent.ACTION_VIEW, opens.single().action)
            assertEquals("com.google.android.youtube", opens.single().`package`)
            assertEquals(MangoRelaxYoutubeSupport.topics.first { it.id == "fire" }.url, opens.single().dataString)
        }
        compose.onNodeWithTag("mango_relax_source_MEDITATION").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_direct_wake_video").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(2, opens.size)
            assertEquals("https://www.youtube.com/watch?v=o6gPmP20WrM", opens.last().dataString)
        }
        compose.onNodeWithTag("mango_relax_source_STORY").performScrollTo().performClick()
        compose.onNodeWithTag("mango_relax_direct_wolne_lektury").performScrollTo().performClick()
        compose.runOnIdle {
            assertEquals(3, opens.size)
            assertEquals("https://www.youtube.com/c/WolneLekturyYT", opens.last().dataString)
        }
    }

    @Test fun offlineMixRemainsUntilExplicitOnlineTapAndBrowserFallbackStopsIt() {
        val opens = mutableListOf<Intent>()
        val services = mutableListOf<Intent>()
        val stops = mutableListOf<Intent>()
        val sessionsAtLaunch = mutableListOf<MangoSleepSession?>()
        var wrappedContext: Context? = null
        try {
            compose.setContent {
                val activity = LocalContext.current
                val owner = requireNotNull(LocalActivityResultRegistryOwner.current)
                val wrapped = remember(activity) {
                    object : ContextWrapper(activity) {
                        override fun startForegroundService(service: Intent?): ComponentName {
                            val value = requireNotNull(service)
                            services.add(value)
                            return requireNotNull(value.component)
                        }
                        override fun stopService(name: Intent?): Boolean {
                            stops.add(requireNotNull(name))
                            return true
                        }
                        override fun startActivity(intent: Intent?) {
                            val value = requireNotNull(intent)
                            opens.add(value)
                            sessionsAtLaunch.add(MangoSleepPlayback.session.value)
                            if (value.`package` != null) throw ActivityNotFoundException()
                        }
                    }
                }
                SideEffect { wrappedContext = wrapped }
                CompositionLocalProvider(LocalContext provides wrapped,
                    LocalActivityResultRegistryOwner provides owner) { MojaDietaAiTheme {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                        RecoveryCard(SportsData(), LocalDate.now())
                    }
                } }
            }
            compose.onNodeWithTag("mango_sleep_expand").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_source_OFFLINE").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_scene_RAIN").performScrollTo().performClick()
            compose.runOnIdle {
                assertEquals(1, services.size)
                assertNotNull(MangoSleepPlayback.session.value)
            }
            compose.onNodeWithTag("mango_relax_source_STORY").performScrollTo().performClick()
            compose.onNodeWithTag("mango_relax_stop_offline").performScrollTo().assertExists()
            compose.runOnIdle {
                assertNotNull(MangoSleepPlayback.session.value)
                assertTrue(stops.isEmpty())
                assertTrue(opens.isEmpty())
            }
            compose.onNodeWithTag("mango_relax_youtube_bedtime").performScrollTo().performClick()
            compose.runOnIdle {
                assertNull(MangoSleepPlayback.session.value)
                assertEquals(1, stops.size)
                assertEquals(2, opens.size)
                assertEquals("com.google.android.youtube", opens.first().`package`)
                assertNull(opens.last().`package`)
                assertEquals(opens.first().dataString, opens.last().dataString)
                assertEquals(listOf(null, null), sessionsAtLaunch)
            }
        } finally {
            wrappedContext?.let { MangoSleepPlayback.stop(it) }
        }
    }
}
