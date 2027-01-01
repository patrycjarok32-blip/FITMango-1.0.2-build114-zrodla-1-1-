package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class InstagramWorkoutImportTest {
    @Test fun arbitraryStrengthCaptionMergesOnlyRepeatedExerciseAndRequiresMissingRestChoice() {
        val result = InstagramWorkoutImport.strength("""
            Przysiady — 3 × 12, przerwa 60 s
            Wyciskanie hantli — 4 x 8
            ---
            Wyciskanie hantli — 4 x 8
            Przerwa: 90 s
            Martwy ciąg — 3 serie po 10 powtórzeń
        """.trimIndent())
        assertTrue(result.issues.toString(), result.issues.isEmpty())
        assertEquals(listOf("Przysiady", "Wyciskanie hantli", "Martwy ciąg"), result.rows.map { it.name })
        assertEquals(listOf(3, 4, 3), result.rows.map { it.sets })
        assertEquals(listOf(12, 8, 10), result.rows.map { it.reps })
        assertEquals(listOf(60, 90, null), result.rows.map { it.restSeconds })
        val src = InstagramWorkoutImport.source("", "https://www.instagram.com/reel/strengthOne/")
        assertNull(InstagramWorkoutImport.strengthDraft("PUSH", result, null, src))
        val draft = requireNotNull(InstagramWorkoutImport.strengthDraft("PUSH", result, 45, src))
        assertEquals(listOf(60, 90, 45), draft.exercises.map { it.restSeconds })
        assertTrue(draft.description.contains("wybrana przez użytkownika"))
        assertEquals("Siłowy", draft.category)
        assertNull(draft.minutes)
    }

    @Test fun independentReelsAreNotMergedByMultipleSourceLinksOrConflictingRows() {
        val source = InstagramWorkoutImport.source(
            "https://www.instagram.com/reel/abc/ https://instagram.com/reel/xyz/", "")
        assertNotNull(source.error)
        val repeated = InstagramWorkoutImport.source(
            "https://www.instagram.com/reel/abc/?foo=bar", "https://www.instagram.com/reels/abc/")
        assertNull(repeated.error)
        assertEquals("https://www.instagram.com/reel/abc/", repeated.link)
        val mismatched = InstagramWorkoutImport.source("https://instagram.com/reel/abc/", "https://instagram.com/reel/xyz/")
        assertNotNull(mismatched.error)
        val parsed = InstagramWorkoutImport.strength("Przysiad – 3×12\n---\nPrzysiad – 4×12")
        assertNull(InstagramWorkoutImport.strengthDraft("Siłowy", parsed, 60, InstagramWorkoutImport.Source(null)))
        val one = InstagramWorkoutImport.strength("Przysiad – 3×12")
        assertNull(InstagramWorkoutImport.strengthDraft("Siłowy", one, 60, source))
    }

    @Test fun rangesAreNotSilentlyConvertedToSingleStrengthOrTimedNumbers() {
        val source = InstagramWorkoutImport.Source(null)
        val variedReps = InstagramWorkoutImport.strength("Przysiady – 3×12–15")
        assertNull(InstagramWorkoutImport.strengthDraft("LEGS", variedReps, 60, source))
        val variedSets = InstagramWorkoutImport.strength("Przysiady – 3–4×12")
        assertNull(InstagramWorkoutImport.strengthDraft("LEGS", variedSets, 60, source))
        val variedTime = InstagramWorkoutImport.timed("Pajacyki – 30–45 s")
        assertNull(InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO, variedTime, source))
    }

    @Test fun timedMobilityStoresSecondsWithoutInventingDistanceOrSpeed() {
        val data = InstagramWorkoutImport.timed("Rozgrzewka — 5 min\nRozciąganie bioder — 45 s\nSpokojny oddech — 2 min")
        assertTrue(data.issues.toString(), data.issues.isEmpty())
        assertEquals(465, data.seconds)
        val draft = requireNotNull(InstagramWorkoutImport.timedDraft("Mobilność", InstagramWorkoutImport.Kind.MOBILITY,
            data, InstagramWorkoutImport.Source("https://www.instagram.com/reel/mobility2/")))
        assertEquals("Mobilność i stretching", draft.category)
        assertNull(draft.minutes) // total is not an integer minute; exact total stays in description
        assertTrue(draft.description.contains("7 min 45 s"))
        assertTrue(draft.description.contains("Rozciąganie bioder • 45 s"))
        assertFalse(draft.description.contains("km/h"))
        assertTrue(draft.exercises.isEmpty())
    }

    @Test fun numberedTimedCardioCanMergeButAmbiguousUnnumberedFragmentsAndGapsCannot() {
        val source = InstagramWorkoutImport.Source(null)
        val result = InstagramWorkoutImport.timed("Minuty 1–5 — Rozgrzewka\nMinuty 6–10 — Marsz\n---\nMinuty 6–10 — Marsz\nMinuty 11–15 — Schłodzenie")
        assertTrue(result.issues.toString(), result.issues.isEmpty())
        assertEquals(900, result.seconds)
        assertEquals(15, InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO, result, source)?.minutes)
        val ambiguous = InstagramWorkoutImport.timed("Rozgrzewka – 5 min\n---\nPajacyki – 30 s")
        assertNull(InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO, ambiguous, source))
        val gap = InstagramWorkoutImport.timed("Minuty 1–5 — Rozgrzewka\nMinuty 8–10 — Marsz")
        assertNull(InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO, gap, source))
        val rounds = InstagramWorkoutImport.timed("3 rundy\nPajacyki – 30 s")
        assertNull(InstagramWorkoutImport.timedDraft("Cardio", InstagramWorkoutImport.Kind.CARDIO, rounds, source))
    }

    @Test fun distinctReelsAppendSeparateStablePlansAndPreserveExistingHistoryAndPlans() {
        val day = LocalDate.parse("2027-01-01")
        val existing = SportPlan(day.toString(), "PULL", false, listOf(PlannedExercise("Wiosłowanie", 3, 10)), sessionId = "existing")
        val record = SportSession("watch", "Spacer", "2027-01-01T10:00:00Z", "2027-01-01T10:30:00Z", "Health Connect")
        val original = SportsData(plans = listOf(existing), history = listOf(record))
        val strength = requireNotNull(InstagramWorkoutImport.strengthDraft("LEGS", InstagramWorkoutImport.strength("Przysiad – 3×12"), 60,
            InstagramWorkoutImport.Source("https://www.instagram.com/reel/first/")))
        val mobility = requireNotNull(InstagramWorkoutImport.timedDraft("Mobility", InstagramWorkoutImport.Kind.MOBILITY,
            InstagramWorkoutImport.timed("Oddech — 2 min"), InstagramWorkoutImport.Source("https://www.instagram.com/reel/second/")))
        val data = InstagramWorkoutImport.append(InstagramWorkoutImport.append(original, day, strength), day, mobility)
        assertEquals(3, data.plans.size)
        assertEquals(3, data.plans.map { it.sessionId }.distinct().size)
        assertEquals(listOf(day.toString(), day.toString(), day.toString()), data.plans.map { it.date })
        assertEquals(original.history, data.history)
        assertEquals(original.sets, data.sets)
        assertEquals(existing, data.plans.first())
        assertTrue(data.plans[1].description.contains("/first/"))
        assertTrue(data.plans[2].description.contains("/second/"))
        assertNull(data.plans[1].targetDistanceKm)
        assertNull(data.plans[2].targetDistanceKm)
        assertFalse(data.plans[1].rest)
        assertFalse(data.plans[2].rest)
    }
}
