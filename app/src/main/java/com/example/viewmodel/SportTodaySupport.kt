package com.example.viewmodel

import java.time.LocalDate
import java.util.Locale

internal enum class TodaySessionKind(val label: String) {
    STRENGTH("Siłowy"), RUN("Bieg"), BIKE("Rower"), MOBILITY("Mobilność / stretching"),
    TREADMILL("Bieżnia"), WALK("Spacer"), CARDIO("Cardio"), OTHER("Inna aktywność")
}

internal enum class TodaySessionStatus(val label: String) {
    PLANNED("Zaplanowano"), ACTIVE("W toku"), COMPLETE("Zaliczono")
}

internal data class TodaySessionRow(
    val key: String,
    val plan: SportPlan,
    val kind: TodaySessionKind,
    val status: TodaySessionStatus,
)

internal data class SportTodaySummary(
    val sessions: List<TodaySessionRow>,
    val activeWorkout: WorkoutSession?,
    val isRestDay: Boolean,
) {
    val nextSession: TodaySessionRow?
        get() = sessions.firstOrNull { it.status == TodaySessionStatus.PLANNED }
}

internal object SportTodaySupport {
    fun build(today: LocalDate, data: SportsData, workouts: List<WorkoutSession>): SportTodaySummary {
        val plans = data.plans.filter { it.date == today.toString() }
        val sessions = plans.filterNot { it.rest }.mapIndexed { index, plan ->
            val status = when (MangoWorkoutInsights.plannedStatus(plan, data, workouts)) {
                "✓ Wykonany" -> TodaySessionStatus.COMPLETE
                "▶ W trakcie" -> TodaySessionStatus.ACTIVE
                else -> TodaySessionStatus.PLANNED
            }
            TodaySessionRow(sessionKey(plan, index), plan, kind(plan), status)
        }
        return SportTodaySummary(
            sessions,
            workouts.filter { it.ended == 0L }.maxByOrNull { it.started },
            plans.any { it.rest },
        )
    }

    fun latestCompletedStrength(today: LocalDate, workouts: List<WorkoutSession>): WorkoutSession? =
        workouts.filter { it.date == today.toString() && it.ended > 0L && it.entries.any { entry -> entry.done } }
            .maxWithOrNull(compareBy<WorkoutSession> { it.ended }.thenBy { it.id })

    fun sessionKey(plan: SportPlan, index: Int): String = plan.sessionId.ifBlank { "legacy:$index" }

    fun kind(plan: SportPlan): TodaySessionKind {
        val category = plan.category.lowercase(Locale.ROOT)
        val text = ("${plan.title} $category").lowercase(Locale.ROOT)
        return when {
            plan.exercises.isNotEmpty() -> TodaySessionKind.STRENGTH
            listOf("stretch", "rozciąg", "mobilno", "joga", "yoga", "pilates").any { it in text } -> TodaySessionKind.MOBILITY
            listOf("bieżni", "treadmill").any { it in text } -> TodaySessionKind.TREADMILL
            listOf("run", "bieg", "jogging").any { it in text } -> TodaySessionKind.RUN
            listOf("rower", "cycling", "biking").any { it in text } -> TodaySessionKind.BIKE
            listOf("spacer", "walking", "wędrówka").any { it in text } -> TodaySessionKind.WALK
            category == "siłowy" || category == "wzmacnianie" -> TodaySessionKind.STRENGTH
            category == "cardio" -> TodaySessionKind.CARDIO
            else -> TodaySessionKind.OTHER
        }
    }
}
