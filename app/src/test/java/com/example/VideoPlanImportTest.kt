package com.example

import androidx.test.core.app.ApplicationProvider
import android.content.Context
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class VideoPlanImportTest {
    @Test fun userPlanIsReusableWithTwoVideosOnDaySixAndExplicitRestDays() {
        val rows = VideoPlanImport.parseText(VideoPlanImport.exampleText)
        assertEquals(8, rows.size)
        val template = VideoPlanImport.create(rows, VideoPlanImport.exampleName, 7)
        assertEquals(6, template.workouts.size)
        assertEquals(195, template.workouts.sumOf { it.minutes })
        assertEquals(setOf(3, 7), template.restDays)
        assertEquals(listOf(10, 33), template.workouts.filter { it.day == 6 }.map { it.minutes })
        assertEquals("", template.startedOn)
        assertTrue(template.workouts.all { it.completedAt == 0L && VideoPlanImport.canonicalUrl(it.url) != null })
        assertEquals(rows, VideoPlanImport.parseText(VideoPlanImport.textFor(template)))
    }
    @Test fun localScreenshotReadsTwoCardsButNeverGuessesSelectedDayOrMissingDuration() {
        val text = """
            TYDZIEŃ 1
            1 2 3 4 5 6 7
            RÓŻNE POZIOMY
            Brzuch na stojąco
            BEZ SPRZĘTU
            MIX IT
            WZMACNIANIE
            10
            min
            DLA ŚREDNIOZAAWANSOWANYCH
            Przerażająca
            tabata
            BEZ SPRZĘTU
            INTERWAŁY
            CARDIO
            33
            min
        """.trimIndent()
        val rows = VideoPlanImport.parsePhoto(text, 4)
        assertEquals(listOf("Brzuch na stojąco", "Przerażająca tabata"), rows.map { it.title })
        assertEquals(listOf("10", "33"), rows.map { it.minutes })
        assertTrue(rows.all { it.day.isEmpty() })
        assertEquals(listOf("6", "6"), VideoPlanImport.assignPhotoDays(rows, 6).map { it.day })
        val rest = VideoPlanImport.parsePhoto("TYDZIEŃ 1\n1 2 3 4 5 6 7\nRest day\nCzas na relaks!", 5).single()
        assertTrue(rest.rest)
        assertEquals("", rest.day)
        val unknown = VideoPlanImport.parsePhoto("RÓŻNE POZIOMY\nBrzuch na stojąco\nBEZ SPRZĘTU", 6).single()
        assertEquals("", unknown.minutes)
        assertFalse(VideoPlanImport.newPhotoDigest("same", listOf("same")))
        assertTrue(VideoPlanImport.newPhotoDigest("different", listOf("same")))
    }
    @Test fun textDraftRejectsUnknownTimeAndDaysButAllowsMissingPublicLinkAndNoDuplicates() {
        val raw = VideoPlanImport.parseText("https://youtu.be/ZEG-EerKMtY\nhttps://youtu.be/ZEG-EerKMtY")
        assertEquals(1, raw.size)
        assertNotNull(VideoPlanImport.error(raw, "Plan", 7))
        val fixed = raw.single().copy(day = "1", title = "Trening", minutes = "30", url = "")
        assertNull(VideoPlanImport.error(listOf(fixed), "Plan", 7))
        assertEquals("", VideoPlanImport.create(listOf(fixed), "Plan", 7).workouts.single().url)
        assertNotNull(VideoPlanImport.error(listOf(fixed, fixed), "Plan", 7))
        assertNotNull(VideoPlanImport.error(listOf(fixed, VideoPlanImport.Row(day = "1", rest = true)), "Plan", 7))
        assertNotNull(VideoPlanImport.error(listOf(fixed.copy(url = "https://youtube.com.evil.test/watch?v=ZEG-EerKMtY")), "Plan", 7))
        assertEquals("https://www.youtube.com/watch?v=ZEG-EerKMtY", VideoPlanImport.canonicalUrl("https://youtu.be/ZEG-EerKMtY?si=hello"))
    }
    @Test fun startCopyPreservesOriginalAndEarlierHistoryAndDoesNotCreateSportSessions() {
        val day = LocalDate.parse("2026-12-26")
        val old = VideoChallenge("legacy", "Old", 7, listOf(VideoWorkout("old-w", 1, "Cardio", 20, "Cardio", "", 100)), "2026-11-01")
        val template = VideoPlanImport.create(VideoPlanImport.parseText(VideoPlanImport.exampleText), "Nowy", 7)
        val initial = VideoPlanImport.addTemplate(listOf(old), template)
        val started = VideoPlanImport.startCopy(initial, template.id, day.plusDays(1), day)
        assertEquals(initial, started.dropLast(1))
        assertTrue(started.last().workouts.all { it.completedAt == 0L })
        assertTrue(started.last().workouts.none { w -> template.workouts.any { it.id == w.id } })
        assertEquals(2, VideoPlanImport.day(started, day.plusDays(6)).workouts.size)
        assertEquals(1, VideoPlanImport.day(started, day.plusDays(3)).restPlans.size)
        assertEquals(0, VideoPlanImport.day(started, day).workouts.size)
        assertTrue(runCatching { VideoPlanImport.startCopy(started, template.id, day.plusDays(1), day) }.isFailure)
        assertTrue(runCatching { VideoPlanImport.addTemplate(initial, template.copy(id = "other")) }.isFailure)
        assertTrue(runCatching { VideoPlanImport.startCopy(initial, template.id, day.minusDays(1), day) }.isFailure)
        val context = ApplicationProvider.getApplicationContext<Context>()
        val originalSports = SportsSupport.read(context)
        VideoChallengeStore.write(context, started)
        assertEquals(started, VideoChallengeStore.read(context))
        assertEquals(originalSports, SportsSupport.read(context))
    }
    @Test fun oldChallengeWithoutRestFieldsStillLoads() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val legacy = """[{"id":"old","title":"Dawny","days":7,"startedOn":"2026-11-01","workouts":[{"id":"w","day":1,"title":"Trening","minutes":20,"category":"Cardio","url":"","completedAt":1234}]}]"""
        context.getSharedPreferences("FITMangoUsability", 0).edit().putString("video_challenges_v1", legacy).commit()
        val old = VideoChallengeStore.read(context).single()
        assertTrue(old.restDays.isEmpty())
        assertEquals("", old.sourceTemplateId)
        assertEquals(1234L, old.workouts.single().completedAt)
    }
}
