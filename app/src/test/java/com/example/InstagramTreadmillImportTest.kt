package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test

class InstagramTreadmillImportTest {
    private val screenshots = """
        -10 KG DO LUTEGO
        30-MINUTOWY TRENING CARDIO NA BIEŻNI
        MINUTY 1–5 — ROZGRZEWKA
        • Nachylenie: 0–3%
        • Prędkość: 3,5–4 km/h
        MINUTY 6–10 — ZWIĘKSZANIE INTENSYWNOŚCI
        Nachylenie: 6–8%
        Prędkość: 4–4,5 km/h
        MINUTY 11–15 — MOCNIEJSZY BLOK
        Nachylenie: 8–10%
        Prędkość: 4–4,5 km/h
        ---
        MINUTY 11–15 — MOCNIEJSZY BLOK
        Nachylenie: 8–10%
        Prędkość: 4–4,5 km/h
        MINUTY 16–20 — ZMNIEJSZENIE
        INTENSYWNOŚCI
        Nachylenie: 6–8%
        Prędkość: 4–4,5 km/h
        MINUTY 21–25 — OSTATNI MOCNY BLOK
        Nachylenie: 10–12%
        Prędkość: 3,5–4,5 km/h
        MINUTY 26–30 — SCHŁODZENIE
        ---
        MINUTY 26–30 — SCHŁODZENIE
        Nachylenie: 0–3%
        Prędkość: 3–3,5 km/h
        150 polubień, nie musisz trenować na czczo
    """.trimIndent()

    @Test fun overlappingScreenshotsRecoverExactlySixStagesAndNoWeightClaim() {
        val parsed = InstagramTreadmillImport.parse(screenshots)
        assertEquals(30, parsed.durationHint)
        assertTrue(parsed.problems(30).toString(), parsed.problems(30).isEmpty())
        assertEquals(listOf(1, 6, 11, 16, 21, 26), parsed.stages.map { it.from })
        assertEquals(listOf(5, 10, 15, 20, 25, 30), parsed.stages.map { it.to })
        assertEquals(listOf("0–3", "6–8", "8–10", "6–8", "10–12", "0–3"), parsed.stages.map { it.incline.text })
        assertEquals(listOf("3,5–4", "4–4,5", "4–4,5", "4–4,5", "3,5–4,5", "3–3,5"), parsed.stages.map { it.speed.text })
        val saved = requireNotNull(InstagramTreadmillImport.scheme(parsed, 30, ""))
        assertFalse(saved.description.contains("10 KG"))
        assertFalse(saved.description.contains("polubień"))
    }

    @Test fun conflictingAndMissingFieldsOrUnexpectedEndCannotBeSaved() {
        val conflicting = InstagramTreadmillImport.parse(screenshots + "\n---\nMinuty 6–10\nNachylenie: 8–9%\nPrędkość: 4–4,5 km/h")
        assertNull(InstagramTreadmillImport.scheme(conflicting, 30, ""))
        val missing = InstagramTreadmillImport.parse("Minuty 1–5\nNachylenie: 1%\n---\nPrędkość: 3 km/h")
        assertNull(InstagramTreadmillImport.scheme(missing, 5, ""))
        assertNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(screenshots), 35, ""))
        val gap = InstagramTreadmillImport.parse("Minuty 1–5 | Nachylenie: 1% | Prędkość: 3 km/h\nMinuty 7–10 | Nachylenie: 2% | Prędkość: 4 km/h")
        assertNull(InstagramTreadmillImport.scheme(gap, 10, ""))
    }

    @Test fun unexpectedOrUnsafeRangesAndMissingDurationAreRejected() {
        val invalid = InstagramTreadmillImport.parse("Minuty 1–5\nNachylenie: 10–20%\nPrędkość: 4 km/h")
        assertNull(InstagramTreadmillImport.scheme(invalid, 5, ""))
        val invalidSpeed = InstagramTreadmillImport.parse("Minuty 1–5\nNachylenie: 2%\nPrędkość: 8–4 km/h")
        assertNull(InstagramTreadmillImport.scheme(invalidSpeed, 5, ""))
        val good = InstagramTreadmillImport.parse("Minuty 1–5\nNachylenie: 2%\nPrędkość: 4 km/h")
        assertNull(InstagramTreadmillImport.scheme(good, null, ""))
        assertNotNull(InstagramTreadmillImport.scheme(good, 5, ""))
        assertFalse(InstagramTreadmillImport.parse("https://www.instagram.com/reel/example/").issues.isEmpty())
    }

    @Test fun canonicalSourceAndCopyOfPlannedDescriptionRestoreOriginalRanges() {
        val scheme = requireNotNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(screenshots),
            30, "https://www.instagram.com/reel/Codex123/?igsh=private"))
        assertEquals("https://www.instagram.com/reel/Codex123/", scheme.source)
        assertNull(InstagramTreadmillImport.sourceLink("https://instagram.com.evil/reel/abc"))
        assertNull(InstagramTreadmillImport.sourceLink("http://www.instagram.com/reel/abc"))
        val plan = SportPlan("2027-01-05", "Bieżnia", false, category = "Cardio",
            description = scheme.description, targetMinutes = 30, sessionId = "reel")
        assertEquals(scheme, InstagramTreadmillImport.fromPlan(plan.copy(date = "2027-01-12", sessionId = "copy")))
        assertNull(InstagramTreadmillImport.fromPlan(plan.copy(targetMinutes = 20)))
        assertNull(InstagramTreadmillImport.fromPlan(plan.copy(description = "Regular training")))
    }

    @Test fun sixtySecondTimerStagesRespectOriginalAndCapsIncludingGentleEdges() {
        val scheme = requireNotNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(screenshots), 30, ""))
        val timer = scheme.timerPlan(3, 4.0)
        assertEquals(1_800_000L, timer.durationMillis)
        assertEquals(listOf("0%", "3%", "3%", "3%", "3%", "0%"), timer.stages.map { it.incline })
        assertEquals("3", timer.stages.first().speed)
        assertEquals("3", timer.stages.last().speed)
        assertNotNull(timer.stageAt(1_799_999L))
        assertNull(timer.stageAt(1_800_000L))
        assertEquals("Minuty 21–25", timer.stageAt(1_200_000L)?.name)
        assertEquals("25:00", PostStrengthTreadmill.formatTime(1_500_000L, duration = timer.durationMillis))
        assertEquals(1_500_000L, PostStrengthTreadmill.elapsed(0, 0, 1_500_000L, timer.durationMillis))
        val higherCap = scheme.timerPlan(12)
        assertEquals("10%", higherCap.stages[4].incline)
        assertEquals("0%", higherCap.stages.first().incline)
    }

    @Test fun onlyManualCompatibleWatchLinkCanCompleteImportedScheme() {
        val scheme = requireNotNull(InstagramTreadmillImport.scheme(InstagramTreadmillImport.parse(screenshots), 30, ""))
        val date = java.time.LocalDate.parse("2027-01-01")
        val start = date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant()
        val plan = SportPlan(date.toString(), "Bieg na bieżni", false, category = "Cardio",
            description = scheme.description, targetMinutes = 30, sessionId = "scheme")
        val record = SportSession("watch-run", "Bieżnia", start.toString(), start.plusSeconds(1800).toString(),
            "Health Connect", activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL)
        val unrelated = record.copy(id = "run-outside", activityType =
            androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_RUNNING)
        val data = SportsData(plans = listOf(plan), history = listOf(record, unrelated))
        assertNull(PlannedActivityMatching.match(plan, data))
        assertEquals(listOf(plan), PlannedActivityMatching.linkOptions(record, data, emptyList()))
        assertTrue(PlannedActivityMatching.linkOptions(unrelated, data, emptyList()).isEmpty())
        val linked = PlannedActivityMatching.applyLink(plan.sessionId, record.id, data, emptyList())
        assertEquals(record, PlannedActivityMatching.match(plan, linked))
        assertEquals(data.history, linked.history)
    }

}
