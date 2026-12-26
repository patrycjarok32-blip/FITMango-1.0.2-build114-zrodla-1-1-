package com.example

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.viewmodel.SportRecordDisplay
import com.example.viewmodel.SportSession
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportTodaySupport
import com.example.viewmodel.TodaySessionKind
import com.example.ui.components.SportGlyph
import com.example.ui.components.sportRecordGlyph
import org.junit.Assert.assertEquals
import org.junit.Test

class SportRecordDisplayTest {
    private val record = SportSession(
        "a", "Bieg w parku", "2026-11-16T10:00:00Z", "2026-11-16T10:28:00Z",
        "Zegarek", distanceKm = 5.2,
    )

    @Test fun recordedTypeWinsOverTitleAndTreadmillGetsItsOwnIcon() {
        val belt = record.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL)
        assertEquals(TodaySessionKind.TREADMILL, SportRecordDisplay.kind(belt))
        assertEquals("5,2 km · 28 min · 5:23 /km", SportRecordDisplay.metrics(belt))
        val bike = record.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_BIKING)
        assertEquals(TodaySessionKind.BIKE, SportRecordDisplay.kind(bike))
        assertEquals("5,2 km · 28 min", SportRecordDisplay.metrics(bike))
    }

    @Test fun unknownTypesAreNeutralAndInvalidOrMissingFieldsAreOmitted() {
        assertEquals(TodaySessionKind.OTHER, SportRecordDisplay.kind(record.copy(activityType = Int.MAX_VALUE)))
        assertEquals(TodaySessionKind.OTHER, SportRecordDisplay.kind(record))
        val run = record.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING,
            distanceKm = Double.NaN, activeKcal = -25.0)
        assertEquals("28 min", SportRecordDisplay.metrics(run))
        assertEquals("", SportRecordDisplay.metrics(run.copy(end = "bad")))
    }

    @Test fun watchExerciseTypesHaveSpecificIconsWithoutChangingMatchingCategory() {
        val types = mapOf(
            ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE to SportGlyph.ROWING,
            ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL to SportGlyph.ELLIPTICAL,
            ExerciseSessionRecord.EXERCISE_TYPE_STAIR_CLIMBING to SportGlyph.STAIRS,
            ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL to SportGlyph.SWIMMING,
            ExerciseSessionRecord.EXERCISE_TYPE_DANCING to SportGlyph.DANCE,
            ExerciseSessionRecord.EXERCISE_TYPE_YOGA to SportGlyph.YOGA,
            ExerciseSessionRecord.EXERCISE_TYPE_PILATES to SportGlyph.PILATES,
            ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING to SportGlyph.HIIT,
            ExerciseSessionRecord.EXERCISE_TYPE_BIKING_STATIONARY to SportGlyph.STATIONARY_BIKE,
            ExerciseSessionRecord.EXERCISE_TYPE_RUNNING_TREADMILL to SportGlyph.TREADMILL,
            ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING to SportGlyph.STRENGTH,
        )
        types.forEach { (id, glyph) ->
            assertEquals(glyph, sportRecordGlyph(record.copy(title = "Trening", activityType = id)))
        }
        val rower = record.copy(title = "Wioślarz", activityType = ExerciseSessionRecord.EXERCISE_TYPE_ROWING_MACHINE)
        assertEquals(TodaySessionKind.CARDIO, SportRecordDisplay.kind(rower))
        assertEquals(SportGlyph.STRENGTH, sportRecordGlyph(rower.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)))
        assertEquals(SportGlyph.ROWING, sportRecordGlyph(rower.copy(activityType = ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT)))
        assertEquals(SportGlyph.ROWING, sportRecordGlyph(rower.copy(activityType = null)))
        assertEquals(SportGlyph.OTHER, sportRecordGlyph(rower.copy(activityType = Int.MAX_VALUE)))
    }

    @Test fun plannedTreadmillAndOutdoorRunHaveSeparateIcons() {
        val belt = SportPlan("2026-11-16", "Bieg na bieżni", false, category = "Cardio")
        assertEquals(TodaySessionKind.TREADMILL, SportTodaySupport.kind(belt))
        assertEquals(TodaySessionKind.RUN, SportTodaySupport.kind(belt.copy(title = "Long Run")))
        assertEquals(TodaySessionKind.WALK, SportTodaySupport.kind(belt.copy(title = "Spacer")))
    }
}
