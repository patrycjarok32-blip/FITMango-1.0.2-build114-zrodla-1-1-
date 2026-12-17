package com.example

import com.example.viewmodel.PostStrengthTreadmill
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import org.junit.Assert.*
import org.junit.Test

class PostStrengthTreadmillTest {
    @Test fun requiresThisSuccessfulSaveAndAtLeastOneDoneSet() {
        val pending = WorkoutSession("legDay", "2026-12-17", "LEGS", 10,
            listOf(WorkoutEntry("Przysiad", 1, 8, 10.0, true)))
        val finished = pending.copy(ended = 100)
        assertFalse(PostStrengthTreadmill.shouldOffer(null, finished))
        assertFalse(PostStrengthTreadmill.shouldOffer("other", finished))
        assertFalse(PostStrengthTreadmill.shouldOffer(pending.id, pending))
        assertFalse(PostStrengthTreadmill.shouldOffer(finished.id, finished.copy(entries = emptyList())))
        assertTrue(PostStrengthTreadmill.shouldOffer(finished.id, finished))
    }

    @Test fun stagesFillExactlyTwentyMinutesAndTimerOnlyCountsWhileRunning() {
        val plan = PostStrengthTreadmill
        assertEquals(1_200_000L, plan.totalMillis)
        assertEquals("Rozgrzewka", plan.stageAt(239_999L)?.name)
        assertEquals("Marsz", plan.stageAt(240_000L)?.name)
        assertEquals("Schłodzenie", plan.stageAt(960_000L)?.name)
        assertNull(plan.stageAt(1_200_000L))
        assertEquals(75_000L, plan.elapsed(75_000L, -1L, 900_000L))
        assertEquals(80_000L, plan.elapsed(75_000L, 900_000L, 905_000L))
        assertEquals(plan.totalMillis, plan.elapsed(75_000L, 1L, 10_000_000L))
    }
}
