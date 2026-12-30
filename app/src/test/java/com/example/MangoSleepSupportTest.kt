package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.sleep.*
import com.example.viewmodel.*
import java.time.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MangoSleepSupportTest {
    private val utc = ZoneId.of("UTC")
    @Test fun reminderIsOneNightSlotAcrossMidnightAndCannotCatchUp() {
        val settings = MangoSleepSettings("00:30", "08:00", true)
        fun at(text: String) = Instant.parse(text).atZone(utc)
        assertNull(MangoSleepSupport.windDownSlot(settings, at("2026-12-29T23:29:00Z")))
        assertEquals("2026-12-30", MangoSleepSupport.windDownSlot(settings, at("2026-12-29T23:30:00Z")))
        assertEquals("2026-12-30", MangoSleepSupport.windDownSlot(settings, at("2026-12-30T00:20:00Z")))
        assertNull(MangoSleepSupport.windDownSlot(settings, at("2026-12-30T00:30:00Z")))
        assertNull(MangoSleepSupport.windDownSlot(settings.copy(reminderEnabled = false), at("2026-12-29T23:45:00Z")))
    }
    @Test fun dstUsesActualHourAndLocalNightDate() {
        val london = ZoneId.of("Europe/London")
        val settings = MangoSleepSettings("01:30", "08:00", true)
        fun at(text: String) = Instant.parse(text).atZone(london)
        assertEquals("2027-03-28", MangoSleepSupport.windDownSlot(settings, at("2027-03-28T00:45:00Z")))
        assertNull(MangoSleepSupport.windDownSlot(settings, at("2027-03-28T01:30:00Z")))
        assertEquals("2027-10-31", MangoSleepSupport.windDownSlot(settings, at("2027-10-30T23:45:00Z")))
        assertNull(MangoSleepSupport.windDownSlot(settings, at("2027-10-31T01:15:00Z")))
    }
    @Test fun localSettingsAndMixPersistWithoutPlaying() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val settings = MangoSleepSettings("00:15", "08:15", false)
        MangoSleepPreferences.save(context, settings)
        val preset = MangoSleepPreset(MangoSoundMix(rain = .2f, waves = .6f), 45, 5, true)
        MangoSleepPreferences.savePreset(context, preset)
        assertEquals(settings, MangoSleepPreferences.read(context))
        assertEquals(preset, MangoSleepPreferences.preset(context))
        assertNull(MangoSleepPlayback.session.value)
        assertNull(MangoSleepSupport.parseTime("25:00"))
        assertEquals(0f, preset.mix.with(MangoSound.RAIN, Float.NaN).rain, 0f)
    }
    @Test fun actualTimerPausesAndResumesAndFadesToSilence() {
        val session = MangoSleepSession("a", MangoSleepPreset(timerMinutes = 5, fadeMinutes = 1), 300_000, 300_000, 1000)
        val paused = session.pause(121_000)
        assertEquals(180_000L, paused.remaining(999_000))
        val resumed = paused.resume(1_000_000)
        assertEquals(30_000L, resumed.remaining(1_150_000))
        assertEquals(.5f, resumed.fade(1_150_000), .0001f)
        assertEquals(0f, resumed.fade(1_180_000), .0001f)
        assertEquals("Spokojny wdech", MangoSleepSupport.breathCue(1000))
        assertEquals("Swobodny wydech", MangoSleepSupport.breathCue(5000))
        assertEquals("Oddychaj swobodnie", MangoSleepSupport.breathCue(300_000))
    }
    @Test fun explicitPlaybackStartsServiceAndPauseResumeNeverAutoStarts() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val starts = mutableListOf<android.content.Intent>()
        var stops = 0
        val context = object : android.content.ContextWrapper(app) {
            override fun startForegroundService(service: android.content.Intent?): android.content.ComponentName? {
                starts.add(requireNotNull(service))
                return android.content.ComponentName(app, MangoSleepAudioService::class.java)
            }
            override fun stopService(name: android.content.Intent?): Boolean { stops++; return true }
        }
        try {
            assertNull(MangoSleepPlayback.session.value)
            MangoSleepPlayback.play(context, MangoSleepPreset(MangoSoundMix(0f, 0f, 0f, 0f, 0f)))
            assertTrue(starts.isEmpty())
            MangoSleepPlayback.play(context, MangoSleepPreset())
            assertEquals(MangoSleepAudioService.PLAY, starts.single().action)
            val initial = MangoSleepPlayback.session.value!!
            assertTrue(initial.running)
            MangoSleepPlayback.pause(context)
            assertFalse(MangoSleepPlayback.session.value!!.running)
            assertEquals(1, starts.size)
            assertEquals(1, stops)
            MangoSleepPlayback.play(context, MangoSleepPreset())
            assertEquals(2, starts.size)
            assertNotEquals(initial.id, MangoSleepPlayback.session.value!!.id)
            MangoSleepPlayback.stop(context)
            assertNull(MangoSleepPlayback.session.value)
        } finally { MangoSleepPlayback.stop(context) }
    }
    @Test fun originalNoiseIsBoundedMixedAndSilentAtFadeEnd() {
        val blend = MangoSoundMix(1f, 1f, 1f, 1f, 1f)
        val buffer = ShortArray(960)
        val copy = ShortArray(960)
        val mixer = MangoNoiseMixer(42)
        MangoNoiseMixer(42).fill(copy, blend, 1f, true, 0)
        mixer.fill(buffer, blend, 1f, true, 0)
        assertArrayEquals(copy, buffer)
        repeat(50) { mixer.fill(buffer, blend, 1f, false, it * 40L) }
        assertTrue(buffer.any { it.toInt() != 0 })
        assertTrue(buffer.all { it.toInt() in -8500..8500 })
        mixer.fill(buffer, blend, 0f, false, 1000)
        assertTrue(buffer.all { it.toInt() == 0 })
    }
    @Test fun relaxationScenesAreDistinctPlayableAndBrownNoiseIsBounded() {
        val scenes = MangoRelaxScene.entries
        assertEquals(6, scenes.size)
        assertEquals(scenes.size, scenes.map { it.mix }.distinct().size)
        scenes.forEach { scene ->
            assertTrue(scene.mix.hasSound())
            assertEquals(scene, MangoRelaxScene.forMix(scene.mix))
            val buffer = ShortArray(960)
            val generator = MangoNoiseMixer(42)
            repeat(40) { generator.fill(buffer, scene.mix, 1f, false, 1000L) }
            assertTrue(buffer.any { sample -> sample.toInt() != 0 })
            assertTrue(buffer.all { sample -> sample.toInt() in -8500..8500 })
            generator.fill(buffer, scene.mix, 0f, false, 2000L)
            assertTrue(buffer.all { sample -> sample.toInt() == 0 })
        }
    }
    @Test fun brownNoisePreferenceIsBackwardCompatibleAndSavedWithFavorite() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoSleep", Context.MODE_PRIVATE)
        prefs.edit().clear().putFloat("mix_RAIN", .25f).putInt("timer", 45).commit()
        try {
            val old = MangoSleepPreferences.preset(context)
            assertEquals(.25f, old.mix.rain, 0f)
            assertEquals(0f, old.mix.brown, 0f)
            val favorite = old.copy(mix = MangoRelaxScene.DEEP.mix)
            MangoSleepPreferences.savePreset(context, favorite)
            assertEquals(favorite, MangoSleepPreferences.preset(context))
            assertNull(MangoSleepPlayback.session.value)
        } finally { prefs.edit().clear().commit() }
    }
    @Test fun visualBreathingMatchesAudibleRiseAndFallWithoutHold() {
        assertEquals(0f, MangoSleepSupport.breathExpansion(0), 0f)
        assertEquals(.5f, MangoSleepSupport.breathExpansion(2000), .001f)
        assertEquals(1f, MangoSleepSupport.breathExpansion(4000), .001f)
        assertEquals(.5f, MangoSleepSupport.breathExpansion(6500), .001f)
        assertEquals(0f, MangoSleepSupport.breathExpansion(9000), .001f)
        assertEquals(0f, MangoSleepSupport.breathExpansion(300000), .001f)
    }
    @Test fun compatibleSportsBackupKeepsOptionalWatchTimesAndMissingTimesUnknown() {
        val timed = ActivityDay("2026-12-30", sleepMinutes = 420, sleepStartMillis = 1798581600000L,
            sleepEndMillis = 1798610400000L)
        val data = SportsData(daily = listOf(timed, ActivityDay("2026-12-29", sleepMinutes = 400)))
        val restored = SportsSupport.decode(SportsSupport.encode(data))
        assertEquals(data.daily, restored.daily)
        val old = SportsSupport.decode("""{"daily":[{"date":"2026-12-30","steps":null,"sleep":420}]}""")
        assertEquals(420L, old.daily.single().sleepMinutes)
        assertNull(old.daily.single().sleepStartMillis)
        assertNull(old.daily.single().sleepEndMillis)
    }
    @Test fun emptyRefreshRetainsPreviouslyObservedSleepTimesWithoutClaimingNewRead() {
        val original = ActivityDay("2026-12-30", 1000, 420, true, "z zegarka", 30, 10, 20)
        val initial = SportsData(daily = listOf(original))
        val newer = ActivityDay(original.date, 2200, readAt = 80)
        val merged = ActivityRecoverySupport.mergeImported(initial, null, listOf(newer), 80, "").daily.single()
        assertEquals(2200L, merged.steps)
        assertEquals(420L, merged.sleepMinutes)
        assertEquals(10L, merged.sleepStartMillis)
        assertEquals(20L, merged.sleepEndMillis)
        assertEquals(30L, merged.readAt)
        assertTrue(merged.sources.contains("zachowany"))
        val valid = newer.copy(sleepMinutes = 430, sleepStartMillis = 11, sleepEndMillis = 22)
        assertEquals(valid, ActivityRecoverySupport.mergeImported(initial, null, listOf(valid), 80, "").daily.single())
    }
    @Test fun trendsRequireRealTimesAndUseMidnightSafeWindow() {
        val today = LocalDate.of(2026, 12, 30)
        val now = today.atTime(12, 0).atZone(utc).toInstant()
        val settings = MangoSleepSettings("00:15", "07:30")
        val missing = MangoSleepSupport.trends(SportsData(daily = listOf(ActivityDay(today.toString(), sleepMinutes = 360))),
            today, emptyList(), settings, now, utc)
        assertTrue(missing.durationText.contains("1/7"))
        assertTrue(missing.regularityText.contains("0/7"))
        assertNull(missing.trainingText)
        val nights = (0L..5L).map { n ->
            val date = today.minusDays(n); val start = date.minusDays(1).atTime(23,45).atZone(utc).toInstant()
            val end = date.atTime(7,30).atZone(utc).toInstant()
            ActivityDay(date.toString(), sleepMinutes = 450, sleepStartMillis = start.toEpochMilli(), sleepEndMillis = end.toEpochMilli())
        }
        val history = nights.take(3).mapIndexed { i, row ->
            val sleep = Instant.ofEpochMilli(row.sleepStartMillis!!)
            SportSession("s$i", "Siła", sleep.minusSeconds(7200).toString(), sleep.minusSeconds(3600).toString(), "watch")
        }
        val trend = MangoSleepSupport.trends(SportsData(daily = nights, history = history), today, emptyList(), settings, now, utc)
        assertTrue(trend.regularityText.contains("6/6"))
        assertTrue(trend.trainingText.orEmpty().contains("współwystępowanie"))
    }
}
