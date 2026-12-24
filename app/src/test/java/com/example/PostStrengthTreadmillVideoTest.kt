package com.example

import com.example.viewmodel.PostStrengthTreadmill.Focus
import com.example.viewmodel.PostStrengthTreadmillVideo.select
import com.example.viewmodel.PostStrengthTreadmillVideo.selectForSession
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Assert.*
import org.junit.Test

class PostStrengthTreadmillVideoTest {
    @Test fun picksDifferentVideosForLightUpperLegsAndRecovery() {
        val picks = listOf(select(Focus.UPPER, 3), select(Focus.UPPER, 5), select(Focus.LOWER_OR_FULL, 4),
            select(Focus.UPPER, 8))
        assertEquals(listOf("_yyudi89oe0", "tBNqEwcvYjU", "odFf2WLrO9I", "Br1cFpHWIRM"), picks.map { it.id })
        assertTrue(picks.all { it.url.startsWith("https://www.youtube.com/watch?v=") })
        assertEquals(picks.last(), select(Focus.UPPER, 0))
        assertEquals(picks.last(), select(Focus.LOWER_OR_FULL, 8))
        assertEquals(picks.last(), select(Focus.UNKNOWN, 2))
        assertTrue(picks.first().cue.contains("trenerką"))
    }
    @Test fun rotatesOnlyInstructorLedVideosPerGroupWithoutCountingOpenOrUnfinishedSessions() {
        val groups = listOf(Focus.UPPER to 2, Focus.UPPER to 5, Focus.LOWER_OR_FULL to 4, Focus.UNKNOWN to 0)
        val allIds = mutableSetOf<String>()
        for ((focus, effort) in groups) {
            val history = (1..16).map { i ->
                WorkoutSession("session$i", "2026-12-22", focus.name, i * 10L,
                    listOf(WorkoutEntry("Przykład", 1, 8, 20.0, true)), ended = i * 10L + 1, effort = effort)
            }
            val skipped = listOf(
                history.first().copy(id = "active", ended = 0),
                history.first().copy(id = "empty", entries = emptyList()),
                history.first().copy(id = "other-group", title = focus.name,
                    effort = if (focus == Focus.UNKNOWN) 5 else 9),
            )
            val chosen = history.map { selectForSession(it, (history + skipped).reversed()) { w ->
                if (w.id == "other-group") {
                    if (focus == Focus.UNKNOWN) Focus.LOWER_OR_FULL else Focus.UNKNOWN
                } else Focus.valueOf(w.title)
            }.id }
            val options = com.example.viewmodel.PostStrengthTreadmillVideo.choicesForSession(history.first(), history) { Focus.valueOf(it.title) }
            assertTrue(options.size >= 6)
            assertEquals(options.map { it.id }, chosen.take(options.size))
            assertEquals(chosen.first(), chosen[options.size])
            assertTrue(options.all { it.cue.startsWith("Prowadzenie:") })
            assertTrue(options.none { it.id in setOf("0lTovDFe-VA", "6UcSmZDUPVQ", "fYnA10VmUhA", "AvldXHS4_WE", "8dJ6cG8QH4U", "478TeAxm12g") })
            allIds.addAll(chosen)
        }
        assertEquals(20, allIds.size)
        assertEquals(20, com.example.viewmodel.PostStrengthTreadmillVideo.catalogSize)
    }

    @Test fun videoCuesRespectTheSameInclineAsTheGuidedWalk() {
        val easy = com.example.viewmodel.PostStrengthTreadmill.suggestGuided(Focus.UPPER, 3)
        val moderate = com.example.viewmodel.PostStrengthTreadmill.suggestGuided(Focus.UPPER, 5)
        val hard = com.example.viewmodel.PostStrengthTreadmill.suggestGuided(Focus.LOWER_OR_FULL, 8)
        assertTrue(select(Focus.UPPER, 3).cueForPlan(easy.withInclineLimit(1)).contains("Nie przekraczaj 1%"))
        assertFalse(select(Focus.UPPER, 3).cueForPlan(easy.withInclineLimit(1)).contains("3%"))
        assertTrue(select(Focus.UPPER, 3).cueForPlan(easy.withInclineLimit(2)).contains("Nie przekraczaj 2%"))
        assertTrue(select(Focus.UPPER, 3).cueForPlan(easy.withInclineLimit(12)).contains("Nie przekraczaj 3%"))
        assertTrue(select(Focus.UPPER, 5).cueForPlan(moderate).contains("Nie przekraczaj 2%"))
        assertTrue(select(Focus.LOWER_OR_FULL, 8).cueForPlan(hard.withInclineLimit(12)).contains("1%"))
    }

    @Test fun externalSearchUsesOnlyGenericWalkingKeywordsAndDistinguishesIntensity() {
        val support = com.example.viewmodel.PostStrengthTreadmillVideo
        val gentle = support.searchUrl(Focus.LOWER_OR_FULL, 5)
        val hard = support.searchUrl(Focus.UPPER, 9)
        val steady = support.searchUrl(Focus.UPPER, 5)
        val hills = support.searchUrl(Focus.UPPER, 3)
        assertEquals(gentle, hard)
        assertEquals(gentle, support.searchUrl(Focus.UNKNOWN, 0))
        assertEquals(3, setOf(gentle, steady, hills).size)
        for (url in listOf(gentle, steady, hills)) {
            assertTrue(url.startsWith("https://www.youtube.com/results?search_query="))
            assertTrue(url.contains("walking") && url.contains("trainer") && url.contains("no+running"))
        }
        assertTrue(gentle.contains("no+incline"))
        assertTrue(hills.contains("incline+treadmill"))
    }
}
