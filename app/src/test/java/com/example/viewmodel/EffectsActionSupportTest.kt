package com.example.viewmodel

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.data.BodyMeasurementEntity
import com.example.data.MealPlanEntity
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class EffectsActionSupportTest {
    private val today = LocalDate.parse("2026-06-29")
    private val start = today.minusDays(28)
    private val profile = UserProfileEntity(age = 40, heightCm = 172f, currentWeightKg = 65f,
        goal = "Redukcja", targetCalories = 2000)
    private fun day(d: LocalDate, kcal: Int = 2000, target: Int = 2000, complete: Boolean = true) =
        HabitDay(d.toString(), kcal, 110, 190, 65, 1500, target, 400, 2500, listOf("Posiłek"), emptyList(), complete)
    private fun days(from: LocalDate = start, until: LocalDate = today.minusDays(1), kcal: Int = 2000) =
        generateSequence(from) { it.plusDays(1) }.takeWhile { it <= until }.map { day(it, kcal) }.toList()
    private fun approvals(d: List<HabitDay>) = d.map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 0.0, "food", !it.nutritionComplete) }
    private fun weights(from: LocalDate = start, offsets: List<Long> = listOf(0, 3, 7, 10, 16, 21, 24, 27), kg: (Long) -> Float = { 65f }) =
        offsets.map { d -> WeightLogEntity(date = from.plusDays(d).toString(), weightKg = kg(d)) }
    private fun waist(from: LocalDate = start, end: LocalDate = today.minusDays(1), last: Float = 80f) = listOf(
        BodyMeasurementEntity(date = from.toString(), weightKg = 0f, waistCm = 80f),
        BodyMeasurementEntity(date = end.toString(), weightKg = 0f, waistCm = last))
    private fun build(d: List<HabitDay> = days(), c: List<EnergyConfirmation> = approvals(d),
        w: List<WeightLogEntity> = weights(), m: List<BodyMeasurementEntity> = waist(),
        sports: SportsData = SportsData(), breaks: List<DietBreak> = emptyList(), phases: List<ReductionPhase> = emptyList(),
        settings: EffectsSettings = EffectsSettings(), p: UserProfileEntity = profile,
        meals: List<MealPlanEntity> = emptyList(), ingredients: List<com.example.data.RecipeIngredientEntity> = emptyList(),
        energy: List<DailyEnergy> = emptyList()) = EffectsActionSupport.build(today, w, m, d, c, p, sports, emptyList(),
            settings, breaks, phases, energy, meals, ingredients, Instant.parse("2026-06-29T12:00:00Z"), ZoneId.of("UTC"))

    @Test fun stableWeightAndWaistWithReliableFoodShowsObservedStagnationAndNoCut() {
        val r = build()
        val window = requireNotNull(r.current)
        assertEquals(EffectsActionSupport.Finding.NO_VISIBLE_CHANGE, r.finding)
        assertEquals(28, window.calendarDays)
        assertEquals(8, window.weightDays)
        assertEquals(2000.0, window.meanKcal!!, .001)
        assertEquals(2000, window.tdee!!)
        assertTrue(r.action.contains("dietetykiem"))
        assertEquals(0.0, window.waist!!.delta, .001)
        assertFalse(r.action.contains("obniż"))
        assertEquals(2000, profile.targetCalories)
        // Wearable energy does not drive the estimate.
        val inflated = days().map { DailyEnergy(it.date, 5000.0, true, 1L) }
        assertEquals(window.tdee, build(energy = inflated).current!!.tdee)
    }

    @Test fun twentyOneDaysAllowCalibrationWithThreeWeighInsPerWeekAndAdequateDiary() {
        val from = today.minusDays(21)
        val d = days(from)
        val w = weights(from, listOf(0, 3, 6, 9, 13, 15, 18, 20))
        val r = build(d = d, w = w, m = waist(from), settings = EffectsSettings(lastAdjustment = from.toString()))
        assertEquals(21, r.current!!.calendarDays)
        assertEquals(2000, r.current!!.tdee!!)
        val sparse = build(d = d, w = w.take(5), m = emptyList(), settings = EffectsSettings(lastAdjustment = from.toString()))
        assertNull(sparse.current!!.tdee)
        assertEquals(EffectsActionSupport.Finding.INSUFFICIENT, sparse.finding)
    }

    @Test fun incompleteAndStaleApprovalsAndEstimatedPlatePortionsDoNotCreateTdee() {
        val d = days().mapIndexed { index, row -> if (index < 5) row.copy(nutritionComplete = false) else row }
        val r = build(d = d, c = approvals(d).mapIndexed { index, a -> if (index == 9) a.copy(foodFingerprint = "stale") else a })
        assertNull(r.current!!.tdee)
        assertEquals(1, r.current!!.unapprovedDays)
        assertEquals(5, r.current!!.estimatedDays)
        assertTrue(r.action.contains("Sprawdź kompletność"))
        val meal = MealPlanEntity(id = 1, dayOfWeek = start.toString(), mealType = "Obiad",
            recipeTitle = "Gulasz", servings = .5f, calories = 300, isCompleted = true, completedDate = start.toString())
        val plate = PlateWeightSupport.row(1L, 1L, 150f, PlateWeightSupport.Reference(300f, true))
        val audited = build(meals = listOf(meal), ingredients = listOf(plate)).current!!
        assertEquals(listOf(start), audited.estimatedPortions)
        assertEquals(27, audited.preciseDays)
        assertEquals(1, audited.estimatedDays)
        val missing = build(d = days().dropLast(7)).current!!
        assertEquals(7, missing.missingFoodDays)
        assertNull(missing.tdee)
        assertEquals(2000.0, missing.meanKcal!!, .01)
    }

    @Test fun waistAndComparableLiftsMaySuggestRecompositionButNotMeasuredFat() {
        val sport = SportsData(sets = listOf(SportSet("a", start.toString(), "Wiosłowanie", 10, 10.0, 1),
            SportSet("b", today.minusDays(2).toString(), "Wiosłowanie", 10, 12.0, 2),
            SportSet("c", today.minusDays(2).toString(), "Wiosłowanie", 2, 30.0, 3)))
        val r = build(m = waist(last = 78f), sports = sport)
        assertEquals(EffectsActionSupport.Finding.POSSIBLE_RECOMPOSITION, r.finding)
        assertEquals(1, r.current!!.higherLifts)
        assertEquals(10, r.current!!.lifts.single().reps)
        assertTrue(r.evidence.contains("nie pomiar składu ciała"))
        assertTrue(r.action.contains("Utrzymaj"))
    }

    @Test fun observedRecoveryOverridesMoreTrainingAndStepsAreComparedWithoutGuessing() {
        val sport = SportsData(daily = (0L..27).map { n -> ActivityDay(start.plusDays(n).toString(),
            steps = if (n < 21) 8500 else 6000, sleepMinutes = if (n >= 21) 320 else 450) })
        val r = build(sports = sport)
        assertEquals(-2500.0, r.current!!.stepChange!!, .01)
        assertEquals(7, r.current!!.shortSleepNights)
        assertNotNull(r.recoveryReason)
        assertTrue(r.action.contains("regeneracja"))
        assertTrue(r.action.contains("nie dokładaj cardio"))
        val estimated = build(sports = sport.copy(daily = sport.daily.map { it.copy(sleepEstimated = true, sleepMinutes = 450) }))
        assertEquals(0, estimated.current!!.sleepDays)
        assertNull(estimated.current!!.recentSleepHours)
    }

    @Test fun dietBreakExcludesAllPauseDaysAndComparesOnlySeparateStages() {
        val pause = DietBreak(today.minusDays(8), today.minusDays(5))
        val oldStart = pause.start.minusDays(28)
        val food = days(oldStart, pause.start.minusDays(1), 2100) +
            days(pause.start, pause.through, 4500) + days(pause.resumes, today.minusDays(1), 1900)
        val w = weights(oldStart) + weights(pause.resumes, listOf(0, 3))
        val r = build(d = food, w = w, m = waist(oldStart, pause.start.minusDays(1)), breaks = listOf(pause))
        assertEquals(EffectsActionSupport.Finding.NEW_STAGE, r.finding)
        assertEquals(4, r.current!!.calendarDays)
        assertEquals(pause.resumes, r.current!!.from)
        assertEquals(1900.0, r.current!!.meanKcal!!, .01)
        assertNull(r.current!!.tdee)
        assertEquals(pause.start.minusDays(1), r.prior!!.through)
        assertEquals(2100, r.prior!!.tdee!!)
        val active = build(breaks = listOf(DietBreak(today.minusDays(1), today.plusDays(3))))
        assertEquals(EffectsActionSupport.Finding.PAUSED, active.finding)
        assertNull(active.current)
        assertNull(active.prior)
        assertFalse(active.action.contains("zatwierdzaj"))
    }

    @Test fun savedTargetChangeAndActualCycleDayMatchesAreIndependentOfWatchCalories() {
        val changed = days().mapIndexed { i, d -> if (i < 10) d.copy(targetCalories = 2200) else d }
        val r = build(d = changed)
        assertEquals(start.plusDays(10), r.current!!.from)
        assertNull(r.current!!.tdee)
        val currentCycle = today.minusDays(5)
        val oldCycle = currentCycle.minusDays(28)
        val more = listOf(2L, 3L).flatMap { offset -> listOf(
            WeightLogEntity(date = oldCycle.plusDays(offset).toString(), weightKg = 66f),
            WeightLogEntity(date = currentCycle.plusDays(offset).toString(), weightKg = 65f)) }
        val matched = build(w = weights() + more, settings = EffectsSettings(cycleStarts = listOf(oldCycle.toString(), currentCycle.toString())))
        assertEquals(2, matched.current!!.cycle!!.count)
        assertEquals(-1.0, matched.current!!.cycle!!.changeKg, .001)
        val crossed = build(w = weights() + more, breaks = listOf(DietBreak(oldCycle.plusDays(2), oldCycle.plusDays(3))),
            settings = EffectsSettings(cycleStarts = listOf(oldCycle.toString(), currentCycle.toString())))
        assertNull(crossed.current!!.cycle)
    }

    @Test fun possibleOverlappingWatchRecordsAreFlaggedWithoutDeletingOrDoubleCountingCalories() {
        val date = start.plusDays(5)
        val a = Instant.parse(date.toString() + "T09:00:00Z")
        val b = a.plusSeconds(60)
        val kind = ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        val sport = SportsData(history = listOf(
            SportSession("a", "Siłowy", a.toString(), a.plusSeconds(1800).toString(), "watch", 100.0, activityType = kind),
            SportSession("b", "Siłowy", b.toString(), b.plusSeconds(1800).toString(), "sync", 100.0, activityType = kind)))
        val r = build(sports = sport)
        assertEquals(listOf(date), r.current!!.possibleOverlaps)
        assertEquals(1, r.current!!.strengthSessions)
        assertEquals(2000, r.current!!.tdee!!)
        assertEquals(2, sport.history.size)
        assertTrue(r.action.contains("nakładające"))
    }
}
