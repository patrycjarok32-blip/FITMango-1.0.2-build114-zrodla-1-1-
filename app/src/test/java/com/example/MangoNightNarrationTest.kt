package com.example

import android.content.Context
import android.speech.tts.Voice
import androidx.test.core.app.ApplicationProvider
import com.example.sleep.*
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MangoNightNarrationTest {
    @Test fun goodnightUsesSavedFavoriteAndAwakeningIsQuietAndLimited() {
        val favorite = MangoSleepPreset(MangoRelaxScene.OCEAN.mix, 45, 5, true)
        assertEquals(favorite, MangoNightSupport.goodnight(favorite))
        val silent = favorite.copy(mix = MangoSoundMix(0f, 0f, 0f, 0f, 0f, 0f), breathing = false)
        val usable = MangoNightSupport.goodnight(silent)
        assertTrue(usable.mix.hasSound())
        assertEquals(silent.timerMinutes, usable.timerMinutes)
        listOf(10, 15).forEach { minutes ->
            val next = MangoNightSupport.awakening(minutes)
            assertEquals(minutes, next.timerMinutes)
            assertEquals(3, next.fadeMinutes)
            assertFalse(next.breathing)
            assertTrue(next.mix.hasSound())
            assertTrue(MangoSound.entries.all { next.mix.level(it) <= .2f })
            assertTrue(next.timerMinutes in MangoSleepSupport.timerOptions)
        }
        assertNull(MangoSleepPlayback.session.value)
    }

    @Test fun offlinePolishVoiceNeverChoosesNetworkOrUninstalledVoice() {
        fun voice(name: String, language: Locale, network: Boolean, features: Set<String> = emptySet(), quality: Int = 300) =
            Voice(name, language, quality, 200, network, features.toMutableSet())
        val local = voice("pl-local", Locale.forLanguageTag("pl-PL"), false)
        val cloud = voice("pl-cloud", Locale.forLanguageTag("pl-PL"), true, quality = 500)
        val missing = voice("pl-missing", Locale.forLanguageTag("pl-PL"), false, setOf("notInstalled"), 500)
        val other = voice("en-local", Locale.UK, false, quality = 500)
        assertEquals(local, MangoNarrationSupport.offlinePolishVoice(listOf(cloud, missing, other, local)))
        assertNull(MangoNarrationSupport.offlinePolishVoice(listOf(cloud, missing, other)))
        assertNull(MangoNarrationSupport.offlinePolishVoice(emptyList()))
    }

    @Test fun scriptsAreLocalCompleteAndOfferAllFourCategories() {
        assertEquals(20, MangoNarration.entries.size)
        assertEquals(20, MangoNarration.entries.map { it.title }.distinct().size)
        assertEquals(20, MangoNarration.entries.map { it.segments.joinToString() }.distinct().size)
        assertEquals(5, MangoNarration.entries.count { it.category == MangoNarrationCategory.GUIDED })
        assertEquals(6, MangoNarration.entries.count { it.category == MangoNarrationCategory.STORY })
        assertEquals(4, MangoNarration.entries.count { it.category == MangoNarrationCategory.VISUALIZATION })
        assertEquals(5, MangoNarration.entries.count { it.category == MangoNarrationCategory.MIND })
        MangoNarration.entries.forEach { item ->
            assertTrue(item.segments.size >= 5)
            assertTrue(item.segments.all { it.text.length in 25..4000 && it.pauseAfterMillis in 2000L..15000L })
            assertEquals(item.segments.size, item.segments.map { it.text }.distinct().size)
        }
    }

    @Test fun narrationAndAmbientAreMutuallyExclusiveAndOnlyStartFromExplicitAction() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val starts = mutableListOf<android.content.Intent>()
        val wrapper = object : android.content.ContextWrapper(app) {
            override fun startForegroundService(service: android.content.Intent?): android.content.ComponentName {
                val intent = requireNotNull(service)
                starts.add(intent)
                return requireNotNull(intent.component)
            }
            override fun stopService(name: android.content.Intent?): Boolean = true
        }
        try {
            assertTrue(starts.isEmpty())
            MangoSleepPlayback.play(wrapper, MangoSleepPreset())
            MangoNarrationPlayback.play(wrapper, MangoNarration.LANTERN)
            assertEquals(1, starts.size)
            assertNull(MangoNarrationPlayback.session.value)
            MangoSleepPlayback.pause(wrapper)
            MangoNarrationPlayback.play(wrapper, MangoNarration.BODY_SCAN)
            assertEquals(1, starts.size)
            MangoSleepPlayback.stop(wrapper)
            MangoNarrationPlayback.play(wrapper, MangoNarration.BODY_SCAN)
            assertEquals(2, starts.size)
            assertEquals(MangoSleepNarrationService.PLAY, starts.last().action)
            val first = requireNotNull(MangoNarrationPlayback.session.value)
            MangoSleepPlayback.play(wrapper, MangoSleepPreset())
            assertEquals(2, starts.size)
            assertNull(MangoSleepPlayback.session.value)
            MangoNarrationPlayback.update(first.id, 1)
            assertEquals(1, MangoNarrationPlayback.session.value?.segment)
            MangoNarrationPlayback.stop(wrapper)
            MangoNarrationPlayback.play(wrapper, MangoNarration.GARDEN)
            val next = requireNotNull(MangoNarrationPlayback.session.value)
            assertNotEquals(first.id, next.id)
            MangoNarrationPlayback.finish(first.id)
            assertEquals(next.id, MangoNarrationPlayback.session.value?.id)
            MangoNarrationPlayback.finish(next.id, MangoNarrationPlayback.offlineUnavailable)
            assertNull(MangoNarrationPlayback.session.value)
            assertTrue(MangoNarrationPlayback.message.value.orEmpty().contains("polskiego głosu offline"))
        } finally {
            MangoSleepPlayback.stop(wrapper)
            MangoNarrationPlayback.stop(wrapper)
        }
    }
}
