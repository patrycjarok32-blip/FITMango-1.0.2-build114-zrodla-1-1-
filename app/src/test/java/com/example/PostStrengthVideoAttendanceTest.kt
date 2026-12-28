package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PostStrengthVideoAttendanceTest {
    private val zone = ZoneId.systemDefault()
    private val day = LocalDate.of(2026, 12, 10)
    private val started = day.atTime(18, 0).atZone(zone).toInstant()
    private val confirmed = started.plusSeconds(1200)
    private val watch = SportSession("watch-cardio", "Bieg na bieżni", started.toString(),
        confirmed.toString(), "watch", 94.0, 1.8, ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL)
    private fun pending(data: SportsData = SportsData()) = PostStrengthVideoAttendanceSupport.opened(
        data, "strength", "Br1cFpHWIRM", "Marsz z trenerką", started.toEpochMilli(), "video-one", zone)
    private fun complete(data: SportsData = SportsData()) =
        PostStrengthVideoAttendanceSupport.confirm(pending(data), "video-one", confirmed.toEpochMilli())

    @Test fun confirmationIsExplicitIdempotentAndNeverInventsExerciseMinutesOrCalories() {
        val started = pending()
        assertFalse(started.postStrengthVideos.single().completed)
        assertTrue(started.history.isEmpty())
        assertTrue(PlannedActivityMatching.linkTargets(watch, started, emptyList()).isEmpty())
        val done = PostStrengthVideoAttendanceSupport.confirm(started, "video-one", confirmed.toEpochMilli())
        assertTrue(done.postStrengthVideos.single().completed)
        assertEquals(done, PostStrengthVideoAttendanceSupport.confirm(done, "video-one", confirmed.plusSeconds(100).toEpochMilli()))
        assertTrue(done.history.isEmpty())
        assertTrue(CompletedSportFacts.rows(done, emptyList(), day, day, zone, confirmed.plusSeconds(1)).isEmpty())
        assertTrue(runCatching { pending(done) }.isFailure)
    }

    @Test fun pendingIsDurableAndCancellationNeverDeletesWatchRecord() {
        val p = pending(SportsData(history = listOf(watch)))
        val roundTrip = SportsSupport.decode(SportsSupport.encode(p))
        assertEquals(p, roundTrip)
        assertTrue(runCatching {
            PostStrengthVideoAttendanceSupport.opened(roundTrip, "other", "Br1cFpHWIRM", "Inny",
                started.toEpochMilli(), "new", zone)
        }.isFailure)
        val cancelled = PostStrengthVideoAttendanceSupport.cancel(roundTrip, "video-one")
        assertTrue(cancelled.postStrengthVideos.isEmpty())
        assertEquals(listOf(watch), cancelled.history)
    }

    @Test fun differentSameDayWatchCandidatesRequireExplicitLinkAndStaySingleMeasuredRecord() {
        val second = watch.copy(id = "other", start = started.minusSeconds(3600).toString(),
            end = confirmed.minusSeconds(3600).toString())
        val duplicate = watch.copy(id = "duplicate")
        val d = complete(SportsData(history = listOf(watch, second, duplicate)))
        val row = d.postStrengthVideos.single()
        assertTrue(d.linkedActivities.isEmpty())
        assertEquals(row.key, PlannedActivityMatching.linkTargets(watch, d, emptyList()).single().key)
        assertEquals(row.key, PlannedActivityMatching.linkTargets(second, d, emptyList()).single().key)
        val linked = PlannedActivityMatching.applyLink(row.key, watch.id, d, emptyList())
        assertEquals(mapOf(row.key to watch.id), linked.linkedActivities)
        assertEquals(row.key, PlannedActivityMatching.targetForRecord(duplicate, linked, emptyList())?.key)
        assertTrue(PlannedActivityMatching.linkTargets(second, linked, emptyList()).isEmpty())
        assertEquals(d.history, linked.history)
        val facts = CompletedSportFacts.rows(linked, emptyList(), day, day, zone, confirmed.plusSeconds(60))
        assertEquals(2, facts.size) // two distinct watch workouts, no extra local session
        val undone = PlannedActivityMatching.unlink(row.key, linked)
        assertTrue(undone.linkedActivities.isEmpty())
        assertEquals(linked.postStrengthVideos, undone.postStrengthVideos)
        assertEquals(linked.history, undone.history)
        assertEquals(row.key, PlannedActivityMatching.linkTargets(watch, undone, emptyList()).single().key)
    }

    @Test fun strengthOutdoorRunManualAndDifferentDayAreNotVideoLinkTargets() {
        val d = complete()
        val records = listOf(
            watch.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING),
            watch.copy(title = "Bieg", activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING),
            watch.copy(id = "manual|one"),
            watch.copy(start = started.minusSeconds(86_400).toString(), end = confirmed.minusSeconds(86_400).toString())
        )
        records.forEach { assertTrue(PlannedActivityMatching.linkTargets(it, d, emptyList()).isEmpty()) }
        val plan = SportPlan(day.toString(), "LEGS", false, listOf(PlannedExercise("Przysiad", 3, 10)), sessionId = "plan")
        val workout = WorkoutSession("strength", day.toString(), plan.title, started.minusSeconds(3600).toEpochMilli(),
            listOf(WorkoutEntry("Przysiad", 1, 10, 15.0, true)), ended = started.toEpochMilli(), plannedSessionId = "plan")
        val linkedStrength = d.copy(history = listOf(watch), linkedWorkouts = mapOf(workout.id to watch.id), plans = listOf(plan))
        assertTrue(PlannedActivityMatching.linkTargets(watch, linkedStrength, listOf(workout)).isEmpty())
    }

    @Test fun sportsBackupAcceptsNewAttendanceAndRestoresLegacyDataWithoutLoss() {
        val data = complete(SportsData(history = listOf(watch)))
        val row = data.postStrengthVideos.single()
        val linked = PlannedActivityMatching.applyLink(row.key, watch.id, data, emptyList())
        val raw = SportsSupport.encode(linked)
        UsabilityPreferences.validate(JSONObject().put(SportsSupport.KEY, raw).toString())
        assertEquals(linked, SportsSupport.decode(raw))
        assertFalse(raw.contains("https://"))
        val legacyData = SportsData(history = listOf(watch))
        val legacy = JSONObject(SportsSupport.encode(legacyData)).apply { remove("postStrengthVideos") }.toString()
        UsabilityPreferences.validate(JSONObject().put(SportsSupport.KEY, legacy).toString())
        assertEquals(legacyData, SportsSupport.decode(legacy))
    }
}
