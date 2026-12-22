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
        assertEquals(listOf("JHkYIqhKQYE", "TSTrFpCBBNk", "AvldXHS4_WE", "0lTovDFe-VA"), picks.map { it.id })
        assertTrue(picks.all { it.url.startsWith("https://www.youtube.com/watch?v=") })
        assertEquals(picks.last(), select(Focus.UPPER, 0))
        assertEquals(picks.last(), select(Focus.LOWER_OR_FULL, 8))
        assertEquals(picks.last(), select(Focus.UNKNOWN, 2))
        assertTrue(picks.first().cue.contains("Pomiń bieg") && picks.first().cue.contains("3%"))
    }
    @Test fun rotatesThreeDistinctVideosPerGroupWithoutCountingOpenOrUnfinishedSessions() {
        val groups = listOf(Focus.UPPER to 2, Focus.UPPER to 5, Focus.LOWER_OR_FULL to 4, Focus.UNKNOWN to 0)
        val allIds = mutableSetOf<String>()
        for ((focus, effort) in groups) {
            val history = (1..4).map { i ->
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
            assertEquals(3, chosen.take(3).distinct().size)
            assertEquals(chosen.first(), chosen.last())
            allIds.addAll(chosen)
        }
        assertEquals(12, allIds.size)
    }
}
