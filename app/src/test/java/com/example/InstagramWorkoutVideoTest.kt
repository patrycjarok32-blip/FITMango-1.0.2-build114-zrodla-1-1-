package com.example

import com.example.viewmodel.InstagramTreadmillImport
import com.example.viewmodel.InstagramWorkoutImport
import com.example.viewmodel.InstagramWorkoutVideo
import org.junit.Assert.*
import org.junit.Test

class InstagramWorkoutVideoTest {
    @Test fun samplingIsBoundedAndCoversBothEndsOfClip() {
        val short = InstagramWorkoutVideo.sampleTimes(2500)
        assertEquals(listOf(0L, 500L, 1000L, 1500L, 2000L, 2499L), short)
        val full = InstagramWorkoutVideo.sampleTimes(120_000)
        assertTrue(full.size <= 121)
        assertEquals(0L, full.first())
        assertEquals(119999L, full.last())
        assertTrue(full.zipWithNext().all { (a, b) -> a < b })
        assertTrue(runCatching { InstagramWorkoutVideo.sampleTimes(120001) }.isFailure)
    }

    @Test fun successiveFramesRecoverTreadmillStagesAndIgnoreRepeatedCaptionAndBattery() {
        val a = "18:55 52%\n10-MINUTOWY TRENING\nMinuty 1–5 — rozgrzewka\nNachylenie: 0–3%\nPrędkość: 3,5–4 km/h"
        val b = "18:56 51%\nMinuty 6–10 — marsz\nNachylenie: 6–8%\nPrędkość: 4–4,5 km/h"
        val text = InstagramWorkoutVideo.assemble(listOf(a, a, b, b), InstagramWorkoutImport.Kind.TREADMILL)
        assertFalse(text.contains("52%"))
        val result = InstagramTreadmillImport.parse(text)
        assertEquals(10, result.durationHint)
        assertTrue("OCR: $text; problems: ${result.problems(10)}", result.problems(10).isEmpty())
        assertEquals(2, result.stages.size)
        assertEquals(6.0, result.stages[1].incline.low, 0.0)
    }

    @Test fun accentsInPolishSpeedLabelAreKeptAndRecognized() {
        val raw = "MINUTY 1–5\nNACHYLENIE: 2%\nPRĘDKOŚĆ: 3,5 km/h"
        val text = InstagramWorkoutVideo.assemble(listOf(raw), InstagramWorkoutImport.Kind.TREADMILL)
        assertTrue(text.contains("PRĘDKOŚĆ: 3,5 km/h"))
        val parsed = InstagramTreadmillImport.parse(text)
        assertTrue(parsed.problems(5).toString(), parsed.problems(5).isEmpty())
        assertEquals(3.5, parsed.stages.single().speed.low, 0.0)
    }

    @Test fun conflictingValuesAreNotDiscardedAndMissingStagesAreNotInvented() {
        val a = "Minuty 1–5\nNachylenie 0–3%\nPrędkość 3–4 km/h"
        val b = a.replace("0–3%", "4–6%")
        val result = InstagramTreadmillImport.parse(InstagramWorkoutVideo.assemble(listOf(a, b),
            InstagramWorkoutImport.Kind.TREADMILL))
        assertTrue(result.problems(5).isNotEmpty())
        assertNull(InstagramTreadmillImport.scheme(result, 5, ""))
        assertTrue(runCatching { InstagramWorkoutVideo.assemble(listOf("18:55\nLubię to"), InstagramWorkoutImport.Kind.TREADMILL) }.isFailure)
    }

    @Test fun videoChronologyPreservesTimedStepsAndRepeatedStepAfterInterveningOne() {
        val a = "Pajacyki — 30 s"
        val b = "Przysiady — 20 s"
        val text = InstagramWorkoutVideo.assemble(listOf(a, a, b, b, a), InstagramWorkoutImport.Kind.CARDIO)
        val timed = InstagramWorkoutImport.timed(text)
        assertTrue(timed.issues.toString(), timed.issues.isEmpty())
        assertEquals(listOf("Pajacyki", "Przysiady", "Pajacyki"), timed.rows.map { it.name })
        assertEquals(80, timed.seconds)
    }
}
