package com.example.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SportClayArtTest {
    @Test
    fun trainingArtworkDoesNotReplaceOtherSessionIcons() {
        assertEquals(SportClayArt.DUMBBELL, sportClayFor(SportGlyph.STRENGTH))
        assertEquals(SportClayArt.DUMBBELL, sportClayFor(SportGlyph.PULL))
        assertEquals(SportClayArt.RUNNING_SHOE, sportClayFor(SportGlyph.RUN))
        assertEquals(SportClayArt.RUNNING_SHOE, sportClayFor(SportGlyph.TREADMILL))
        assertNull(sportClayFor(SportGlyph.BIKE))
        assertNull(sportClayFor(SportGlyph.REST))
    }
}
