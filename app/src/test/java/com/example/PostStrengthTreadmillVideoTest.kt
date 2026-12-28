package com.example

import com.example.viewmodel.PostStrengthTreadmill
import com.example.viewmodel.PostStrengthTreadmill.Focus
import com.example.viewmodel.PostStrengthTreadmillVideo
import com.example.viewmodel.PostStrengthTreadmillVideo.Intensity
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Assert.*
import org.junit.Test

class PostStrengthTreadmillVideoTest {
    private fun session(id: String, focus: Focus, effort: Int, start: Long = 10L) =
        WorkoutSession(id, "2026-12-22", focus.name, start,
            listOf(WorkoutEntry("Przykład", 1, 8, 20.0, true)), ended = start + 1, effort = effort)
    private fun focus(w: WorkoutSession) = Focus.valueOf(w.title)

    @Test fun curatedWalkingCatalogExpandsAllGroupsWithoutScenicOrMixedRunWalkVideos() {
        val groups = listOf(Focus.UPPER to 2, Focus.UPPER to 5, Focus.LOWER_OR_FULL to 4, Focus.UNKNOWN to 0,
            Focus.UPPER to 9)
        val allIds = mutableSetOf<String>()
        for ((f, effort) in groups) {
            val w = session("sample", f, effort)
            val actual = PostStrengthTreadmill.suggestGuided(f, effort)
            val choices = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, actual)
            assertTrue("At least eleven options in each group", choices.size >= 11)
            assertEquals(choices.size, choices.distinctBy { it.id }.size)
            assertTrue(choices.all { it.url.matches(Regex("https://www\\.youtube\\.com/watch\\?v=[A-Za-z0-9_-]{11}")) })
            assertTrue(choices.all { it.cue.startsWith("Prowadzenie:") && it.minutes in 10..35 })
            assertTrue(choices.none { it.id in setOf("0lTovDFe-VA", "6UcSmZDUPVQ", "fYnA10VmUhA", "AvldXHS4_WE",
                "8dJ6cG8QH4U", "478TeAxm12g", "j8zGSB43fAI", "qOsYWnbDBEc", "knGgBWtfrvs", "qR4BTLwSKMs", "e4-eeyn3yzo") })
            allIds.addAll(choices.map { it.id })
        }
        assertEquals(24, PostStrengthTreadmillVideo.catalogSize)
        val w = session("upper", Focus.UPPER, 2)
        val peakFour = PostStrengthTreadmill.Plan(PostStrengthTreadmill.Variant.UPPER,
            listOf(PostStrengthTreadmill.Stage("Marsz", 20, "", "3", "4%")))
        val upperAll = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, peakFour)
        assertEquals(PostStrengthTreadmillVideo.catalogSize, upperAll.size)
        assertTrue(upperAll.any { it.id == "wuZ8yFrmNLA" })
        assertTrue(upperAll.any { it.id == "xyeK6AbA6zY" })
    }

    @Test fun recoveryLowerBodyAndUnratedStrengthNeverSuggestSteepOrChallengingAsDirectMatches() {
        val cases = listOf(Focus.UPPER to 0, Focus.LOWER_OR_FULL to 8, Focus.UNKNOWN to 2)
        for ((f, e) in cases) {
            val w = session("recovery", f, e)
            val actual = PostStrengthTreadmill.suggestGuided(f, e).withInclineLimit(1)
            val choices = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, actual)
            assertTrue(choices.size >= 11)
            assertEquals("M0P64m0SXH4", choices.first().id)
            assertTrue(choices.first().isDirectMatch(actual))
            assertTrue(choices.none { it.intensity in setOf(Intensity.HILLS, Intensity.CHALLENGING) })
            assertTrue(choices.any { !it.isDirectMatch(actual) && it.fitLabelForPlan(actual).startsWith("Własne tempo") })
            assertTrue(choices.first().cueForPlan(actual).contains("Nie przekraczaj 1%"))
            assertTrue(choices.filter { it.publishedMaxIncline == null }.none { it.isDirectMatch(actual) })
        }
        val light = session("upper", Focus.UPPER, 2)
        val caution = PostStrengthTreadmill.suggestGuided(Focus.UPPER, 2).withInclineLimit(1)
        val limited = PostStrengthTreadmillVideo.choicesForSession(light, emptyList(), ::focus, caution, recoveryCaution = true)
        assertTrue(limited.none { it.intensity == Intensity.HILLS || it.intensity == Intensity.CHALLENGING })
    }

    @Test fun upperBodyOffersInclineOptionsButManualCapAndUnconfirmedPeakAreExplicit() {
        val w = session("upper", Focus.UPPER, 2)
        val plan = PostStrengthTreadmill.Plan(PostStrengthTreadmill.Variant.UPPER,
            listOf(PostStrengthTreadmill.Stage("Marsz", 20, "", "3", "5%")))
        val options = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, plan)
        val directHills = options.first { it.id == "nYeDVELkWao" }
        assertTrue(directHills.isDirectMatch(plan))
        assertTrue(directHills.fitLabelForPlan(plan).contains("film do 4%"))
        val steep = options.first { it.id == "yWLJhLKywW0" }
        assertFalse(steep.isDirectMatch(plan))
        assertTrue(steep.fitLabelForPlan(plan).contains("ogranicz do 5%"))
        assertTrue(steep.cueForPlan(plan).contains("Nie przekraczaj 5%"))
        val unknown = options.first { it.id == "NHBpciio3ss" }
        assertFalse(unknown.isDirectMatch(plan))
        assertTrue(unknown.fitLabelForPlan(plan).contains("niepotwierdzone"))
        val manual = plan.withInclineLimit(1)
        assertFalse(directHills.isDirectMatch(manual))
        assertTrue(directHills.cueForPlan(manual).contains("Nie przekraczaj 1%"))
    }

    @Test fun historyRotatesEquivalentChoicesWithoutMovingAChallengingVideoAheadOfRecovery() {
        val history = (1..12).map { session("s$it", Focus.UNKNOWN, 0, it * 100L) }
        val current = history.last()
        val baseline = PostStrengthTreadmillVideo.choicesForSession(history.first(), history) { focus(it) }
        val rotated = PostStrengthTreadmillVideo.choicesForSession(current, history) { focus(it) }
        assertEquals(baseline.map { it.id }.toSet(), rotated.map { it.id }.toSet())
        assertEquals("M0P64m0SXH4", baseline.first().id)
        assertEquals(baseline.first(), rotated.first())
        // Compare several consecutive histories, not a fixed permutation that
        // would require rotations to outrank the intensity and safety criteria.
        assertTrue(history.map { PostStrengthTreadmillVideo.choicesForSession(it, history, ::focus).map { film -> film.id } }.distinct().size > 1)
        val skipped = listOf(history.first().copy(id = "open", ended = 0),
            history.first().copy(id = "empty", entries = emptyList()),
            session("other-group", Focus.UPPER, 2))
        assertEquals(rotated, PostStrengthTreadmillVideo.choicesForSession(current, (history + skipped).reversed(), ::focus))
    }

    @Test fun actualGuidedPlanRanksDifferentVideoWhenUnratedUpperOrRecovery() {
        val w = session("unrated-upper", Focus.UPPER, 0)
        val upper = PostStrengthTreadmill.suggestGuided(Focus.UPPER, w)
        assertEquals(3, upper.maximumIncline)
        val adapted = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, upper)
        assertEquals("odFf2WLrO9I", adapted.first().id)
        assertTrue(adapted.first().isDirectMatch(upper))
        assertTrue(adapted.size >= 11)
        assertTrue(adapted.none { it.intensity == Intensity.CHALLENGING || it.intensity == Intensity.HILLS })
        val recovery = PostStrengthTreadmill.Plan(PostStrengthTreadmill.Variant.HARD,
            listOf(PostStrengthTreadmill.Stage("Marsz", 20, "", "2", "1%")))
        val gentle = PostStrengthTreadmillVideo.choicesForSession(w, emptyList(), ::focus, recovery)
        assertEquals("M0P64m0SXH4", gentle.first().id)
        assertTrue(gentle.size >= 11)
    }

    @Test fun externalSearchUsesGenericKeywordsAndRespectsManualLimitOrCaution() {
        val gentle = PostStrengthTreadmillVideo.searchUrl(Focus.LOWER_OR_FULL, 5)
        val hard = PostStrengthTreadmillVideo.searchUrl(Focus.UPPER, 9)
        val steady = PostStrengthTreadmillVideo.searchUrl(Focus.UPPER, 5)
        val hills = PostStrengthTreadmillVideo.searchUrl(Focus.UPPER, 3)
        assertEquals(gentle, hard)
        assertEquals(gentle, PostStrengthTreadmillVideo.searchUrl(Focus.UNKNOWN, 0))
        assertEquals(3, setOf(gentle, steady, hills).size)
        for (url in listOf(gentle, steady, hills)) {
            assertTrue(url.startsWith("https://www.youtube.com/results?search_query="))
            assertTrue(url.contains("walking") && url.contains("trainer") && url.contains("no+running"))
        }
        assertTrue(gentle.contains("no+incline"))
        assertTrue(hills.contains("incline+treadmill"))
        val limited = PostStrengthTreadmill.suggestGuided(Focus.UPPER, 2).withInclineLimit(1)
        assertEquals(gentle, PostStrengthTreadmillVideo.searchUrl(Focus.UPPER, 2, limited))
        assertEquals(gentle, PostStrengthTreadmillVideo.searchUrl(Focus.UPPER, 2, recoveryCaution = true))
    }
}
