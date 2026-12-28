package com.example.viewmodel

import com.example.data.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class EffectsGoalJourneyTest {
    private val today = LocalDate.parse("2026-08-01")
    private val start = today.minusDays(28)
    private val profile = UserProfileEntity(age = 44, heightCm = 168f, goal = "Redukcja", targetCalories = 1800)
    private fun report(settings: EffectsSettings = EffectsSettings(), mass: Float = 61f,
        breaks: List<DietBreak> = emptyList(), sports: SportsData = SportsData(), complete: Boolean = true): EffectsActionSupport.Result {
        val days = (0L..27L).map { HabitDay(start.plusDays(it).toString(), 1800, 110, 180, 65,
            1800, 1800, 500, 2500, listOf("Posiłek"), emptyList(), complete) }
        val approvals = days.map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 0.0, "food", !complete) }
        val weights = (0L..27L step 3).map { WeightLogEntity(date = start.plusDays(it).toString(), weightKg = mass) }
        val measures = listOf(BodyMeasurementEntity(date = start.toString(), weightKg = mass, waistCm = 80f),
            BodyMeasurementEntity(date = today.minusDays(1).toString(), weightKg = mass, waistCm = 80f))
        return EffectsActionSupport.build(today, weights, measures, days, approvals, profile, sports, emptyList(),
            settings, breaks, emptyList(), now = Instant.parse("2026-08-01T12:00:00Z"), zone = ZoneId.of("UTC"))
    }

    @Test fun goalUsesComparableMeanAndReviewNotAutomaticCalorieAdjustment() {
        val settings = EffectsSettings(targetWeightKg = 56.0)
        val j = EffectsGoalJourneySupport.build(report(settings), settings, profile, today)
        assertEquals(56.0, j.target!!, .001)
        assertEquals(61.0, j.actualMean!!, .001)
        assertTrue(j.reviewReady)
        assertEquals(EffectsReviewStep.DIETITIAN, j.step)
        assertFalse(j.nearTarget)
        assertEquals(1800, profile.targetCalories)
    }

    @Test fun nearGoalPrefersMaintenanceAndInvalidLowTargetDoesNotContinueReduction() {
        val s = EffectsSettings(targetWeightKg = 56.0)
        val j = EffectsGoalJourneySupport.build(report(s, mass = 56.3f), s, profile, today)
        assertTrue(j.nearTarget)
        assertEquals(EffectsReviewStep.MAINTENANCE, j.step)
        assertFalse(EffectsGoalJourneySupport.validTarget(50.0, profile))
        val low = s.copy(targetWeightKg = 50.0)
        val invalid = EffectsGoalJourneySupport.build(report(low), low, profile, today)
        assertFalse(invalid.targetValid)
        assertFalse(invalid.reviewReady)
        assertNull(invalid.actualMean)
    }

    @Test fun checkpointHoldsOneActionUntil28NewDaysButRecoveryOverrides() {
        val checkpoint = EffectsReviewCheckpoint(today.minusDays(10).toString(), EffectsReviewStep.KEEP)
        val s = EffectsSettings(targetWeightKg = 56.0, reviewCheckpoint = checkpoint)
        val j = EffectsGoalJourneySupport.build(report(s), s, profile, today)
        assertEquals(checkpoint, j.checkpoint)
        assertEquals(today.plusDays(18), j.reviewAfter)
        assertFalse(j.reviewReady)
        assertEquals(EffectsReviewStep.KEEP, j.step)
        val sport = SportsData(daily = (0L..27L).map { ActivityDay(start.plusDays(it).toString(), sleepMinutes = 300L) })
        val recovery = EffectsGoalJourneySupport.build(report(s, sports = sport), s, profile, today)
        assertEquals(EffectsReviewStep.RECOVERY, recovery.step)
        assertFalse(recovery.reviewReady)
        val expired = s.copy(reviewCheckpoint = checkpoint.copy(date = start.toString()))
        val review = EffectsGoalJourneySupport.build(report(expired), expired, profile, today)
        assertTrue(review.reviewReady)
        assertNull(review.checkpoint)
    }

    @Test fun pauseAndNewStageNeverReuseOldCheckpointForCorrection() {
        val s = EffectsSettings(targetWeightKg = 56.0,
            reviewCheckpoint = EffectsReviewCheckpoint(today.minusDays(10).toString(), EffectsReviewStep.KEEP))
        val paused = EffectsGoalJourneySupport.build(report(s, breaks = listOf(DietBreak(today, today.plusDays(2)))), s, profile, today)
        assertTrue(paused.paused)
        assertNull(paused.step)
        assertNull(paused.actualMean)
        val newStage = EffectsGoalJourneySupport.build(report(s, breaks = listOf(DietBreak(today.minusDays(8), today.minusDays(5)))), s, profile, today)
        assertNull(newStage.checkpoint)
        assertFalse(newStage.reviewReady)
        val incomplete = EffectsGoalJourneySupport.build(report(s.copy(reviewCheckpoint = null), complete = false),
            s.copy(reviewCheckpoint = null), profile, today)
        assertFalse(incomplete.reviewReady)
        assertEquals(EffectsReviewStep.AUDIT, incomplete.step)
    }

    @Test fun oldBackupDecodesAndNewFieldsRoundTripWithoutReplacingOtherSettings() {
        val old = EffectsSupport.decode("{}")
        assertNull(old.targetWeightKg)
        assertNull(old.reviewCheckpoint)
        val s = EffectsSettings(low = 55.0, high = 57.0, targetWeightKg = 56.0,
            cycleStarts = listOf("2026-06-01"), reviewCheckpoint = EffectsReviewCheckpoint(today.toString(), EffectsReviewStep.AUDIT))
        assertEquals(s, EffectsSupport.decode(EffectsSupport.encode(s)))
    }
}
