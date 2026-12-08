package com.example.viewmodel

import androidx.health.connect.client.records.ExerciseSessionRecord
import com.example.data.MealPlanEntity
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.Instant
import java.time.ZoneId

class PlateauAuditSupportTest {
    private val start = LocalDate.parse("2026-11-01")
    private fun date(offset: Long) = start.plusDays(offset)
    private fun food(offset: Long) =
        HabitDay(date(offset).toString(), 2000, 100, 150, 70, 500, 2300, 400, 2000, listOf("Owsianka"), emptyList())

    @Test
    fun separatesDatesNeverCheckedFromCheckedWithNoEstimate() {
        val energy = listOf(DailyEnergy(date(1).toString(), null, true, 1L),
            DailyEnergy(date(2).toString(), 1300.0, true, 1L))
        val result = PlateauAuditSupport.analyze(start, date(2), date(3), emptyList(), energy,
            emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals(listOf(start), result.uncheckedEnergyDates)
        assertEquals(listOf(date(1)), result.missingEnergyDates)
        assertEquals(emptyList<LocalDate>(), result.partialEnergyDates)
    }

    @Test
    fun independentlyReportsMissingPartialAndUsableEnergyWithValidApprovals() {
        val days = (0L..3L).map(::food)
        val approvals = days.map { d -> EnergyConfirmation(d.date, WeeklyEnergySupport.fingerprint(d), 0.0, "food") }
        val energy = listOf(
            DailyEnergy(date(0).toString(), 2500.0, true, 4),
            DailyEnergy(date(1).toString(), 900.0, false, 2),
            DailyEnergy(date(2).toString(), 0.0, true, 3),
            DailyEnergy(date(3).toString(), 2300.0, true, 1),
        )
        val result = PlateauAuditSupport.analyze(start, date(4), date(4), days, energy,
            approvals.map { if (it.date == date(3).toString()) it.copy(foodFingerprint = "stale") else it },
            emptyList(), emptyList(), emptyList())

        assertEquals(listOf(date(2)), result.missingEnergyDates)
        assertEquals(listOf(date(1)), result.partialEnergyDates)
        assertEquals(listOf(start, date(1), date(2)), result.approvedFoodDates)
        assertEquals(listOf(start), result.healthConnectBalanceDates)
    }

    @Test
    fun estimatesOnlyComeFromValidCompletedPlatePortions() {
        fun meal(id: Long, offset: Long, completed: Boolean, servings: Float = .5f) =
            MealPlanEntity(id = id, dayOfWeek = date(offset).toString(), mealType = "Obiad",
                recipeTitle = "Gulasz", servings = servings, calories = 300, isCompleted = completed,
                completedDate = date(offset).toString())
        val meals = listOf(meal(1, 0, true), meal(2, 1, false), meal(3, 2, true),
            meal(4, 3, true, servings = .75f), meal(5, 4, true))
        val rows = meals.map {
            PlateWeightSupport.row(it.id, it.id, 150f, PlateWeightSupport.Reference(300f, it.id != 3L))
        }
        val result = PlateauAuditSupport.analyze(start, date(4), date(4),
            emptyList(), emptyList(), emptyList(), emptyList(), meals, rows)

        assertEquals(listOf(start), result.estimatedPortionDates)
    }

    @Test
    fun flagsNearIdenticalImportedSessionsNotManualCopiesOrMerelyConcurrentWorkouts() {
        fun session(id: String, offset: Long, startMinute: Long, type: Int): SportSession {
            val clock = Instant.parse(date(offset).toString() + "T09:00:00Z").plusSeconds(startMinute * 60)
            return SportSession(id, "Trening", clock.toString(), clock.plusSeconds(1800).toString(),
                source = "Health Connect", activityType = type)
        }
        val running = ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        val cycling = ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        val sessions = listOf(
            session("source-a|11", 0, 0, running), session("source-b|12", 0, 1, running),
            session("source-a|21", 1, 0, running), session("source-b|22", 1, 0, cycling),
            session("source-a|31", 2, 0, running), session("manual|32", 2, 0, running),
            session("source-a|41", 3, 0, running), session("source-b|42", 3, 5, running),
            session("source-a|51", 4, 0, running), session("source-a|51", 4, 0, running),
        )
        val result = PlateauAuditSupport.analyze(start, date(4), date(5),
            emptyList(), emptyList(), emptyList(), sessions, emptyList(), emptyList(), ZoneId.of("UTC"))

        assertEquals(listOf(start), result.overlappingSessionsDates)
    }
}
