package com.example

import com.example.ui.components.FirstFoodReveal
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FoodMotionFeedbackTest {
    @Test fun revealIsConsumedOncePerDialogEvenIfPreviewHasToBeRecomputed() {
        val opened = FirstFoodReveal()
        assertTrue(opened.consume())
        repeat(4) { assertFalse(opened.consume()) }
        assertTrue(FirstFoodReveal().consume())
    }
}
