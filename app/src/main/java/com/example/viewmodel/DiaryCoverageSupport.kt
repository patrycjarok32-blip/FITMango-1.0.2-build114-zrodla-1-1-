package com.example.viewmodel

import java.time.LocalDate

internal enum class DiaryCoverageStatus { APPROVED, CHANGED, PENDING, NO_MEALS }
internal data class DiaryCoverageRow(val date: LocalDate, val day: HabitDay?, val status: DiaryCoverageStatus)

internal object DiaryCoverageSupport {
    fun completedWeek(today: LocalDate, days: List<HabitDay>, approvals: List<EnergyConfirmation>) =
        rows(today.minusDays(7), today.minusDays(1), days, approvals)

    fun rows(from: LocalDate, through: LocalDate, days: List<HabitDay>,
        approvals: List<EnergyConfirmation>): List<DiaryCoverageRow> {
        val byDay = days.distinctBy { it.date }.associateBy { it.date }
        val byApproval = approvals.distinctBy { it.date }.associateBy { it.date }
        return generateSequence(from) { it.plusDays(1) }.takeWhile { it <= through }.map { date ->
            val key = date.toString()
            val day = byDay[key]?.takeIf { it.meals.isNotEmpty() }
            val approval = byApproval[key]
            val status = when {
                day == null -> DiaryCoverageStatus.NO_MEALS
                WeeklyEnergySupport.isFoodConfirmed(day, approval) -> DiaryCoverageStatus.APPROVED
                approval != null -> DiaryCoverageStatus.CHANGED
                else -> DiaryCoverageStatus.PENDING
            }
            DiaryCoverageRow(date, day, status)
        }.toList()
    }
}
