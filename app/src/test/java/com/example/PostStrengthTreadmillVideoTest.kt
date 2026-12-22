package com.example

import com.example.viewmodel.PostStrengthTreadmill.Focus
import com.example.viewmodel.PostStrengthTreadmillVideo.select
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
        assertTrue(picks.first().cue.contains("bez biegu") && picks.first().cue.contains("3%"))
    }
}
