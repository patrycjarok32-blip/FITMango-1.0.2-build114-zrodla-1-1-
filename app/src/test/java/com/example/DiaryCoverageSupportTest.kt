package com.example

import com.example.viewmodel.*
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class DiaryCoverageSupportTest {
    private val today = LocalDate.parse("2026-12-07")

    @Test fun weeklyCoverageUpdatesFromFourToSevenWithoutRequiringHealthConnectOrRegeneratingAi() {
        val week = (1L..7L).map { food(today.minusDays(it), exact = it != 3L) }
        val all = week + food(today) + food(today.minusDays(8))
        val old = week.take(4).map(::approval)
        val snapshot = DiaryCoverageSupport.completedWeek(today, all, old)
        val current = DiaryCoverageSupport.completedWeek(today, all, all.map(::approval))
        assertEquals(4, snapshot.count { it.status == DiaryCoverageStatus.APPROVED })
        assertEquals(7, current.count { it.status == DiaryCoverageStatus.APPROVED })
        assertEquals(today.minusDays(7), current.first().date)
        assertEquals(today.minusDays(1), current.last().date)
        assertTrue(current.any { it.day?.nutritionComplete == false && it.status == DiaryCoverageStatus.APPROVED })
    }

    @Test fun pendingChangedAndEmptyDaysHaveDifferentStatuses() {
        val changed = food(today.minusDays(4))
        val missing = food(today.minusDays(3)).copy(meals = emptyList())
        val pending = food(today.minusDays(2))
        val approved = food(today.minusDays(1))
        val result = DiaryCoverageSupport.rows(today.minusDays(4), today.minusDays(1),
            listOf(changed.copy(calories = 1500), missing, pending, approved),
            listOf(approval(changed), approval(missing), approval(approved)))
        assertEquals(listOf(DiaryCoverageStatus.CHANGED, DiaryCoverageStatus.NO_MEALS,
            DiaryCoverageStatus.PENDING, DiaryCoverageStatus.APPROVED), result.map { it.status })
    }

    private fun approval(day: HabitDay) = EnergyConfirmation(day.date, WeeklyEnergySupport.fingerprint(day),
        0.0, "food", acceptsPartial = !day.nutritionComplete)

    private fun food(day: LocalDate, exact: Boolean = true) = HabitDay(day.toString(), 1600, 100, 160, 54, 1800,
        1700, 400, 2500, listOf("Obiad"), emptyList(), nutritionComplete = exact)
}
