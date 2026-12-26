package com.example

import com.example.viewmodel.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.json.JSONArray

@RunWith(RobolectricTestRunner::class)
class WorkoutRirPersistenceTest {
    @Test fun recordedReserveSurvivesExportRestoreAndAddedSeriesNeverInheritIt() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val active = WorkoutSession("active", "2026-12-26", "PUSH", 10L,
            listOf(WorkoutEntry("Floor press", 1, 8, 10.0, true, 0),
                WorkoutEntry("Floor press", 2, 8, 10.0, true, 5)))
        val extra = WorkoutSessionStore.appendSet(active, "Floor press")
        assertEquals(listOf(0, 5, null), extra.entries.map { it.rir })
        WorkoutSessionStore.write(context, listOf(extra))
        val finished = WorkoutSessionStore.finish(extra, 20L, 5)
        WorkoutSessionStore.write(context, listOf(finished))
        val exported = WorkoutSessionStore.exportJson(context)
        assertEquals(1, WorkoutSessionStore.restorePrevious(context))
        assertEquals(extra, WorkoutSessionStore.read(context).single())
        assertEquals(1, WorkoutSessionStore.importJson(context, exported))
        assertEquals(finished, WorkoutSessionStore.read(context).single())
        val legacy = JSONArray(exported)
        val entries = legacy.getJSONObject(0).getJSONArray("entries")
        for (i in 0 until entries.length()) entries.getJSONObject(i).remove("rir")
        assertEquals(1, WorkoutSessionStore.importJson(context, legacy.toString()))
        assertTrue(WorkoutSessionStore.read(context).single().entries.all { it.rir == null })
    }

    @Test fun invalidReserveDoesNotOverwriteExistingWorkout() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("FITMangoUsability", 0).edit().clear().commit()
        val active = WorkoutSession("active", "2026-12-26", "PUSH", 10L,
            listOf(WorkoutEntry("Floor press", 1, 8, 10.0, true, 2)))
        WorkoutSessionStore.write(context, listOf(active))
        val invalid = JSONArray(WorkoutSessionStore.exportJson(context))
        invalid.getJSONObject(0).getJSONArray("entries").getJSONObject(0).put("rir", 6)
        assertThrows(IllegalArgumentException::class.java) { WorkoutSessionStore.importJson(context, invalid.toString()) }
        assertEquals(active, WorkoutSessionStore.read(context).single())
    }
}
