package com.example

import com.example.viewmodel.MealQueueSupport
import org.junit.Assert.*
import org.junit.Test

class MealQueueAutoScrollTest {
    @Test fun loadingSavedCompletedRowsDoesNotAdvanceButCompletingAPlannedRowDoes() {
        assertFalse(MealQueueSupport.shouldAdvanceAfterCompletion(emptySet(), setOf(42L)))
        assertFalse(MealQueueSupport.shouldAdvanceAfterCompletion(setOf(10L, 11L), setOf(42L)))
        assertTrue(MealQueueSupport.shouldAdvanceAfterCompletion(setOf(10L, 11L), setOf(42L, 10L)))
        assertFalse(MealQueueSupport.shouldAdvanceAfterCompletion(setOf(11L), setOf(42L, 10L)))
        assertFalse(MealQueueSupport.shouldAdvanceAfterCompletion(setOf(10L), emptySet()))
    }
}
