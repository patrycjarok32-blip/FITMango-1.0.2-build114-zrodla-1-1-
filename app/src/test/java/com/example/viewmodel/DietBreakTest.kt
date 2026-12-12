package com.example.viewmodel

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.time.LocalDate
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DietBreakTest {
    private val start = LocalDate.parse("2026-12-24")
    private val end = LocalDate.parse("2027-01-02")

    @Test fun keepsBothEndsInclusiveAndAutomaticallyResumesNextDay() {
        val pause = DietBreak(start, end)
        assertFalse(start.minusDays(1) in pause)
        assertTrue(start in pause)
        assertTrue(end in pause)
        assertEquals(LocalDate.parse("2027-01-03"), pause.resumes)
        assertFalse(pause.resumes in pause)
        assertEquals(setOf(end), DietBreak.pausedDays(listOf(pause), end, 3))
    }

    @Test fun schedulePersistsAndEarlyResumeKeepsPastDaysMarked() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        val old = prefs.all["diet_break_ranges_v1"] as? String
        prefs.edit().remove("diet_break_ranges_v1").commit()
        try {
            val store = DietBreakStore(context)
            store.set(start.minusDays(3), start, end)
            val nextInstance = DietBreakStore(context)
            assertEquals(listOf(DietBreak(start, end)), nextInstance.read())
            val resumed = start.plusDays(2)
            nextInstance.resume(resumed)
            assertEquals(listOf(DietBreak(start, resumed.minusDays(1))), DietBreakStore(context).read())
            assertFalse(store.read().any { resumed in it })
            store.set(resumed, resumed.plusDays(10), resumed.plusDays(11))
            assertEquals(2, store.read().size)
            store.resume(resumed)
            assertEquals(1, store.read().size)
            assertTrue(runCatching { store.set(resumed, resumed, resumed.minusDays(1)) }.isFailure)
        } finally {
            val editor = prefs.edit()
            if (old == null) editor.remove("diet_break_ranges_v1") else editor.putString("diet_break_ranges_v1", old)
            editor.commit()
        }
    }
}
