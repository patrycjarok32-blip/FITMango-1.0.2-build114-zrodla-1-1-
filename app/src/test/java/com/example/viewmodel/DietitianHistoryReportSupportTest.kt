package com.example.viewmodel

import com.example.data.BodyMeasurementEntity
import com.example.data.MealPlanEntity
import com.example.data.RecipeIngredientEntity
import com.example.data.WeightLogEntity
import org.junit.Assert.*
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

class DietitianHistoryReportSupportTest {
    private val today = LocalDate.parse("2026-08-01")
    private val from = today.minusDays(14)
    private fun day(date: LocalDate, kcal: Int = 1800, target: Int = 1800, complete: Boolean = true) =
        HabitDay(date.toString(), kcal, 110, 190, 60, 1800, target, 400, 2500,
            listOf("Nazwa posiłku NIE_DO_EKSPORTU"), emptyList(), complete)

    private fun build(
        diary: List<HabitDay> = emptyList(),
        confirmations: List<EnergyConfirmation> = diary.map { EnergyConfirmation(it.date, WeeklyEnergySupport.fingerprint(it), 0.0, "food", !it.nutritionComplete) },
        weights: List<WeightLogEntity> = emptyList(), measures: List<BodyMeasurementEntity> = emptyList(),
        sports: SportsData = SportsData(), breaks: List<DietBreak> = emptyList(),
        settings: EffectsSettings = EffectsSettings(), meals: List<MealPlanEntity> = emptyList(),
        ingredients: List<RecipeIngredientEntity> = emptyList()
    ) = DietitianHistoryReportSupport.build(today, 14, weights, measures, diary, confirmations, sports,
        emptyList(), breaks, emptyList(), settings, meals = meals, ingredients = ingredients,
        now = Instant.parse("2026-08-01T12:00:00Z"), zone = ZoneId.of("UTC"))

    @Test fun reportWindowUsesOnlyCompletedDaysAndExportsNoRawIdentifiersOrTitles() {
        val d = from.plusDays(2)
        val rows = listOf(day(d), day(today, 5555), day(from.minusDays(1), 6666))
        val sport = SportsData(history = listOf(SportSession("ID_NIE_DO_EKSPORTU", "NAZWA_NIE_DO_EKSPORTU",
            "${d}T14:00:00Z", "${d}T14:30:00Z", "ŹRÓDŁO_NIE_DO_EKSPORTU",
            activityType = androidx.health.connect.client.records.ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING)))
        val report = build(diary = rows, weights = listOf(WeightLogEntity(date = d.toString(), weightKg = 60f)),
            measures = listOf(BodyMeasurementEntity(date = d.toString(), weightKg = 0f, waistCm = 80f)),
            sports = sport)
        assertEquals(from, report.from)
        assertEquals(today.minusDays(1), report.through)
        assertTrue(report.preview.contains("1800 kcal"))
        assertTrue(report.preview.contains("60,0 kg"))
        assertTrue(report.preview.contains("pas 80,0 cm"))
        assertTrue(report.preview.contains("siłowy • 30 min"))
        assertFalse(report.preview.contains("5555"))
        assertFalse(report.preview.contains("6666"))
        assertFalse(report.preview.contains("NIE_DO_EKSPORTU"))
        assertTrue(report.preview.contains("brak zapisu"))
        assertTrue(report.fileName.endsWith(".txt"))
    }

    @Test fun breakAndPreviousStageRemainHistoryButNeverEnterCurrentSummary() {
        val pause = DietBreak(from.plusDays(4), from.plusDays(6))
        val previous = day(from, 2700)
        val paused = day(pause.start, 4500)
        val active = day(pause.resumes, 1800)
        val r = build(diary = listOf(previous, paused, active), breaks = listOf(pause))
        val summary = r.preview.substringBefore("HISTORIA DZIENNA")
        assertTrue(summary.contains("1/7 dni"))
        assertTrue(summary.contains("1800,0 kcal"))
        assertFalse(summary.contains("4500"))
        assertFalse(summary.contains("2700"))
        val history = r.preview.substringAfter("HISTORIA DZIENNA")
        assertTrue(history.contains("${pause.start} • PRZERWA OD DIETY"))
        assertTrue(history.contains("bez zatwierdzania (przerwa)"))
        assertTrue(history.contains("4500 kcal"))
        assertTrue(history.contains("2700 kcal"))
        val during = build(diary = listOf(previous), breaks = listOf(DietBreak(from.plusDays(4), today.plusDays(2))))
        assertTrue(during.preview.contains("Przerwa od diety – brak bieżącej oceny."))
        assertFalse(during.preview.substringBefore("HISTORIA DZIENNA").contains("Średnia"))
    }

    @Test fun missingAndStaleDataAndEstimatedPortionsAreNotIncludedInActiveAverage() {
        val precise = day(from, 1800)
        val partial = day(from.plusDays(1), 4100, complete = false)
        val stale = day(from.plusDays(2), 4200)
        val estimated = day(from.plusDays(3), 4300)
        val rows = listOf(precise, partial, stale, estimated)
        val approval = rows.map { row ->
            EnergyConfirmation(row.date, if (row == stale) "stale" else WeeklyEnergySupport.fingerprint(row), 0.0, "food", !row.nutritionComplete)
        }
        val meal = MealPlanEntity(id = 1, dayOfWeek = estimated.date, mealType = "Obiad",
            recipeTitle = "Gulasz", servings = .5f, calories = 300, isCompleted = true, completedDate = estimated.date)
        val plate = PlateWeightSupport.row(1L, 1L, 150f, PlateWeightSupport.Reference(300f, true))
        val r = build(rows, approval, meals = listOf(meal), ingredients = listOf(plate))
        val summary = r.preview.substringBefore("HISTORIA DZIENNA")
        assertTrue(summary.contains("1/14 dni"))
        assertTrue(summary.contains("1800,0 kcal"))
        assertTrue(r.preview.contains("niepełne dane"))
        assertTrue(r.preview.contains("niezatwierdzone lub zmienione"))
        assertTrue(r.preview.contains("szacunkowa porcja"))
    }

    @Test fun goalChangeStartsSeparateStageAndEmptyActivityReadRemainsUnknown() {
        val old = day(from, 2000, 2000)
        val recent = day(from.plusDays(8), 1900, 1900)
        val sport = SportsData(daily = listOf(ActivityDay(recent.date, steps = 0, sleepMinutes = 420, sleepEstimated = true)))
        val r = build(listOf(old, recent), sports = sport)
        val summary = r.preview.substringBefore("HISTORIA DZIENNA")
        assertTrue(summary.contains("1/6 dni"))
        assertTrue(summary.contains("1900,0 kcal"))
        assertTrue(r.preview.contains("Kroki: 0 • sen: 420 min (szacunek)."))
        assertTrue(r.preview.contains("Kroki: brak odczytu • sen: brak odczytu."))
    }
}
