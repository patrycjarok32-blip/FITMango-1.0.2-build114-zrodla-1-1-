package com.example

import com.example.data.*
import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecompositionTest {
    private val today = LocalDate.parse("2027-02-01")
    private val profile = UserProfileEntity(age = 44, heightCm = 168f, currentWeightKg = 61f,
        gender = "Kobieta", goal = "Rekompozycja", targetCalories = 1900, targetProtein = 114)
    private fun day(d: LocalDate, protein: Int = 114) = HabitDay(d.toString(), 1900, protein, 180, 60,
        2000, 1800, 400, 2500, listOf("Posiłek"), emptyList(), true)

    @Test fun recompositionStartsAtMaintenanceAndDoesNotInheritTheSavedReductionDeficit() {
        val s = EnergyProfileSettings(averageSteps = 8000, sessions = 3, minutes = 60, deficitPercent = 20, proteinPerKg = 1.8)
        val plan = EnergyCalculatorSupport.plan(profile, s)
        val maintenance = EnergyCalculatorSupport.plan(profile.copy(goal = "Utrzymanie"), s)
        assertEquals(maintenance.calories, plan.calories)
        assertEquals(0, plan.adjustment)
        assertEquals(110, plan.protein)
        assertEquals(plan, EnergyCalculatorSupport.plan(profile, s.copy(deficitPercent = 5)))
    }

    @Test fun reportUsesOnlyNewGoalDatesAndComparableLiftsAndConfirmedFood() {
        val start = today.minusDays(27)
        fun weight(d: LocalDate, kg: Float) = WeightLogEntity(date = d.toString(), weightKg = kg)
        val weights = listOf(weight(start.minusDays(1), 90f), weight(start, 61f), weight(start.plusDays(3), 61f),
            weight(today.minusDays(3), 61f), weight(today, 61f), weight(today.plusDays(1), 80f))
        val body = listOf(
            BodyMeasurementEntity(date = start.minusDays(1).toString(), weightKg = 90f, waistCm = 90f),
            BodyMeasurementEntity(date = start.toString(), weightKg = 61f, waistCm = 66f, hipsCm = 92f),
            BodyMeasurementEntity(date = today.toString(), weightKg = 61f, waistCm = 64f, hipsCm = 93f))
        val approved = day(today.minusDays(1))
        val todayFood = day(today, 200)
        val before = day(start.minusDays(1), 10)
        val sports = SportsData(sets = listOf(
            SportSet("old", start.minusDays(1).toString(), "Przysiad", 8, 30.0, 0),
            SportSet("a", start.toString(), "Przysiad", 8, 10.0, 0),
            SportSet("b", today.toString(), "Przysiad", 8, 12.0, 0),
            SportSet("c", today.toString(), "Przysiad", 2, 40.0, 0)),
            daily = listOf(ActivityDay(today.toString(), sleepMinutes = 420), ActivityDay(start.minusDays(1).toString(), sleepMinutes = 700)))
        val report = RecompositionSupport.build(today, 30, start.toString(), weights, body,
            listOf(approved, todayFood, before, day(today.minusDays(2), 99)),
            listOf(approved, todayFood, before).map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 2000.0, "profile") },
            sports, EffectsSettings())
        assertEquals(start, report.from)
        assertEquals(0.0, report.weightChange!!, .001)
        assertEquals(-2.0, report.waist.change!!, .001)
        assertEquals(1.0, report.hips.change!!, .001)
        assertEquals(8, report.lifts.single().reps)
        assertEquals(2.0, report.lifts.single().change.delta, .001)
        assertEquals(1, report.approvedDays)
        assertEquals(114.0, report.meanProtein!!, .001)
        assertEquals(7.0, report.sleepHours!!, .001)
    }

    @Test fun noAutomaticCalorieCorrectionEvenWithAStrongIncreasingOrFallingScaleTrend() {
        val days = (1..29).map { day(today.minusDays(it.toLong())) }
        val confirm = days.map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 2200.0, "profile") }
        listOf(-.14f, .14f).forEach { slope ->
            val weights = (0..29).map { WeightLogEntity(date = today.minusDays(it.toLong()).toString(), weightKg = 61f + it * slope) }
            val report = EffectsSupport.analyze(weights, emptyList(), days, confirm, profile, SportsData(), EffectsSettings(), today, 30)
            assertNotNull(report.trendKgWeek)
            assertEquals(29, report.completeDays)
            assertNull(report.proposedDelta)
            assertTrue(report.reasons.contains("rekompozycji"))
        }
        val empty = RecompositionSupport.build(today, 30, today.toString(), emptyList(), emptyList(), emptyList(), emptyList(), SportsData(), EffectsSettings())
        assertNull(empty.weightChange); assertNull(empty.meanProtein); assertNull(empty.sleepHours)
    }

    @Test fun preservesOldPhaseBackupsAndLabelsNewRecompositionSeparately() {
        val first = ReductionPhase(today.minusDays(50), 61.0, null, null, 1900)
        val second = ReductionPhase(today.minusDays(8), 61.0, 64.0, 92.0, 1900, "Rekompozycja")
        val old = ReductionPhaseSupport.encode(listOf(first)).replace(",\"goal\":\"Redukcja\"", "")
        assertEquals(listOf(first), ReductionPhaseSupport.decode(old))
        val breaks = listOf(DietBreak(today.minusDays(15), today.minusDays(9)))
        val decoded = ReductionPhaseSupport.decode(ReductionPhaseSupport.encode(listOf(first, second)))
        assertEquals(listOf(first, second), decoded)
        assertEquals(listOf("Rekompozycja 1", "Diet Break", "Redukcja 1"),
            ReductionPhaseSupport.periods(decoded, breaks, null, today).map { it.title })
    }
}
