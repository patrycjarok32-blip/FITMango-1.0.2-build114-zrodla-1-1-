package com.example

import com.example.viewmodel.SportSet
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import com.example.viewmodel.WorkoutSmallSuccess
import com.example.viewmodel.WorkoutSmallSuccessSupport
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WorkoutSmallSuccessTest {
    private fun entry(kg: Double, reps: Int = 8, name: String = "Wiosłowanie", done: Boolean = true) =
        WorkoutEntry(name, 1, reps, kg, done)
    private fun workout(id: String, date: String, start: Long, vararg rows: WorkoutEntry, ended: Long = start + 40) =
        WorkoutSession(id, date, "PULL", start, rows.toList(), ended = ended)

    @Test fun comparesOnlySameExerciseAndRepCountAgainstBestOfLatestComparableDay() {
        val now = workout("now", "2026-12-05", 300, entry(24.0), entry(29.0, done = false))
        val staleHigh = workout("stale", "2026-12-01", 100, entry(28.0))
        val previous = workout("previous", "2026-12-03", 150, entry(22.5), entry(20.0))
        val unrelated = workout("unrelated", "2026-12-04", 230,
            entry(10.0, reps = 10), entry(12.0, name = "Przysiad"))
        val result = WorkoutSmallSuccessSupport.evaluate(now, listOf(previous, staleHigh, unrelated, now), SportsData())
        assertEquals(WorkoutSmallSuccess.HigherLoad("Wiosłowanie", 8, 2250, 2400, LocalDate.parse("2026-12-03")), result)
    }

    @Test fun doesNotTreatTheJustSavedSetOrUnfinishedAndUnsavedWorkoutsAsEvidence() {
        val now = workout("now", "2026-12-05", 300, entry(24.0))
        val noCompleted = workout("not-done", "2026-12-04", 190, entry(15.0, done = false))
        val active = workout("active", "2026-12-02", 200, entry(12.0), ended = 0)
        val currentRecord = SportSet("current", now.date, "Wiosłowanie", 8, 24.0, now.ended)
        val sports = SportsData(sets = listOf(currentRecord))
        assertNull(WorkoutSmallSuccessSupport.evaluate(now, listOf(noCompleted, active), sports))
        assertNull(WorkoutSmallSuccessSupport.evaluate(now, listOf(noCompleted, active, now), sports))
        assertNull(WorkoutSmallSuccessSupport.evaluate(active, listOf(active, now), sports))
    }

    @Test fun returnRequiresKnownHistoryAndAccountsForMoreRecentManuallyLoggedStrength() {
        val now = workout("now", "2026-12-05", 300, entry(24.0))
        val previous = workout("previous", "2026-11-20", 150, entry(25.0))
        val workouts = listOf(now, previous)
        assertEquals(WorkoutSmallSuccess.ReturnToStrength(15, LocalDate.parse("2026-11-20")),
            WorkoutSmallSuccessSupport.evaluate(now, workouts, SportsData()))
        val manual = SportSet("manual", "2026-11-30", "Przysiad", 5, 40.0, 200)
        assertNull(WorkoutSmallSuccessSupport.evaluate(now, workouts, SportsData(sets = listOf(manual))))
    }

    @Test fun doesNotAnnounceHigherLoadIfBothWeightsDisplayTheSame() {
        val now = workout("now", "2026-12-05", 300, entry(24.004))
        val previous = workout("previous", "2026-12-04", 200, entry(24.002))
        assertNull(WorkoutSmallSuccessSupport.evaluate(now, listOf(now, previous), SportsData()))
    }
}
