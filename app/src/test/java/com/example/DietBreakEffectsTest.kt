package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.UserProfileEntity
import com.example.data.WeightLogEntity
import com.example.viewmodel.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DietBreakEffectsTest {
    private val pause = DietBreak(LocalDate.parse("2026-12-24"), LocalDate.parse("2027-01-02"))
    private fun day(date: LocalDate, kcal: Int) = HabitDay(date.toString(), kcal, 110, 180, 60, 2000, 1800,
        400, 2500, listOf("Posiłek"), emptyList(), true)
    private fun approval(d: HabitDay) = EnergyConfirmation(d.date, WeeklyEnergySupport.fingerprint(d), 2400.0, "profile")
    private val profile = UserProfileEntity(goal = "Redukcja", targetCalories = 1800)
    private val days = (0L..18L).map { pause.start.minusDays(4).plusDays(it) }.map {
        day(it, if (it in pause) 5000 else if (it < pause.start) 1200 else 1900)
    }
    private val points = days.map { d ->
        val date = LocalDate.parse(d.date)
        WeightLogEntity(date = d.date, weightKg = if (date in pause) 99f else if (date < pause.start) 70f else 60f)
    }
    private fun report(today: LocalDate, range: Int = 30, floor: LocalDate? = DietBreak.analysisFloor(listOf(pause), today)) =
        EffectsSupport.analyze(points, emptyList(), days, days.map(::approval), profile, SportsData(), EffectsSettings(),
            today, range, analysisFloor = floor)

    @Test fun activeBreakDoesNotAskForApprovalOrAnalyzeEvenApprovedDays() {
        val today = pause.start.plusDays(3)
        assertNull(DayClosureReminder.pendingYesterday(today, days, emptyList(), setOf(today)))
        assertNull(DayClosureReminder.pendingYesterday(pause.resumes, days, emptyList(), setOf(pause.through)))
        val r = report(today)
        assertEquals(0, r.periodDays)
        assertEquals(0, r.confirmedDays)
        assertTrue(r.points.isEmpty())
        assertNull(r.meanCalories)
        assertNull(r.proposedDelta)
        assertNull(r.calibratedTdee)
        assertEquals(0, r.calibrationDays)
        assertTrue(r.summary.contains("Przerwa od diety"))
        val guidance = WeeklyGuidanceSupport.build(today, 0, emptyList(), emptyList(), DietBreak.analysisFloor(listOf(pause), today))
        assertTrue(guidance.action.contains("Przerwa"))
    }
    @Test fun afterBreakCurrentStageDoesNotCompareAcrossPauseOrPreviousReduction() {
        val today = pause.resumes.plusDays(4)
        val r = report(today)
        assertEquals(4, r.periodDays)
        assertEquals(4, r.confirmedDays)
        assertTrue(r.points.all { LocalDate.parse(it.date) >= pause.resumes })
        assertEquals(1900.0, r.meanCalories!!, .001)
        assertNull(r.trendKgWeek)
        assertNull(r.calibratedTdee)
        assertNull(r.tdee28)
        assertNull(r.proposedDelta)
        val phase = ReductionPhase(pause.resumes.plusDays(2), 60.0, null, null, 1800)
        assertEquals(phase.start, DietBreak.analysisFloor(listOf(pause), today, listOf(phase)))
        assertEquals(2, report(today, floor = phase.start).periodDays)
    }
    @Test fun weeklyBalanceExcludesEvenPreviouslyApprovedBreakDatesFromNumeratorAndDenominator() {
        val today = pause.resumes.plusDays(2)
        val from = today.minusDays(7)
        val end = today.minusDays(1)
        val pausedDates = DietBreak.pausedDays(listOf(pause), from, 7)
        val c = WeeklyEnergySupport.coverage(days, days.map { DailyEnergy(it.date, 2400.0, true, 1) },
            days.map(::approval), from, end, today, "health", pausedDates)
        assertEquals(5, c.pausedDays)
        assertEquals(2, c.periodDays)
        assertEquals(2, c.approvedDays)
        assertEquals(3800, c.analysis.eatenKcal)
        assertTrue(c.analysis.includedDates.none { LocalDate.parse(it) in pause })
    }
    @Test fun combinedAiContextUsesOnlyCurrentDietStageAndCorrectDenominator() {
        val today = pause.resumes.plusDays(4)
        val r = report(today, 7)
        val payload = JSONObject(ProgressAiContext.build(profile, days, days.map(::approval), SportsData(),
            emptyList(), null, r, today, 7).substringAfter("\n"))
        assertEquals(pause.resumes.toString(), payload.getString("od"))
        assertEquals(0, payload.getInt("dni_bez_zapisu_jedzenia"))
        val facts = payload.getJSONObject("kontrola_danych_obliczenia_lokalne")
        assertEquals(4, facts.getInt("dni_okresu"))
        assertEquals(4, facts.getInt("zatwierdzone_dni"))
        assertEquals(1900.0, facts.getDouble("srednie_kcal"), .001)
    }
    @Test fun sportsReportDoesNotUseBreakMealsButKeepsRecordedTraining() {
        val today = pause.resumes.plusDays(2)
        val session = SportSession("walk", "Spacer", "${pause.through}T12:00:00Z",
            "${pause.through}T12:30:00Z", "Wpis ręczny")
        val r = SportsGraphicsSupport.report(SportsData(history = listOf(session)), days,
            days.map(::approval), today, today.atStartOfDay(java.time.ZoneId.of("UTC")).toInstant(),
            zone = java.time.ZoneId.of("UTC"), analysisFloor = pause.resumes)
        assertEquals(2, r.approved)
        assertEquals(1900.0, r.meanCalories!!, .001)
        assertEquals(1, r.activity.sessions)
        assertEquals(pause.resumes, r.dietAnalysisFloor)
    }

    @Test fun pauseApprovalIsRejectedAtPersistenceAndOldRecordsAreNotDeleted() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = context.getSharedPreferences("FITMangoUsability", Context.MODE_PRIVATE)
        val old = prefs.getString("diet_break_ranges_v1", null)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        try {
            prefs.edit().remove("diet_break_ranges_v1").commit()
            val diary = WeeklyEnergyDiary(context, scope)
            val d = day(pause.start, 4000)
            diary.confirmFood(d, pause.start.plusDays(1))
            prefs.edit().putString("diet_break_ranges_v1", "${pause.start}/${pause.through}").commit()
            assertTrue(diary.confirmations.value.any { it.date == d.date })
            assertTrue(runCatching { diary.confirmFood(day(pause.start.plusDays(1), 4000), pause.resumes) }.isFailure)
            assertTrue(runCatching { diary.confirmFood(day(pause.start.minusDays(1), 1800), pause.start) }.isFailure)
            diary.confirmFood(day(pause.resumes, 1800), pause.resumes.plusDays(1))
            assertTrue(diary.confirmations.value.any { it.date == pause.resumes.toString() })
        } finally {
            scope.cancel()
            val editor = prefs.edit()
            if (old == null) editor.remove("diet_break_ranges_v1") else editor.putString("diet_break_ranges_v1", old)
            editor.commit()
        }
    }
}
