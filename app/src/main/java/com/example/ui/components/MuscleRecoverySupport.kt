package com.example.ui.components

import com.example.viewmodel.MangoWorkoutInsights
import com.example.viewmodel.SportPlan
import com.example.viewmodel.SportsData
import com.example.viewmodel.WorkoutEntry
import com.example.viewmodel.WorkoutSession
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The map describes recorded exercise categories, not measured muscle fatigue or healing.
 * Only completed, dated sets are evidence; a watch recording or the plan alone is not. */
internal object MuscleRecoverySupport {
    internal data class Row(
        val group: TrainingMapGroup,
        val lastRecorded: Instant?,
        val inNextPlan: Boolean,
        val closeRepeat: Boolean,
        val recentSets: Int = 0,
        val latestSets: Int = 0,
        val latestSession: String? = null,
        val latestExercises: List<String> = emptyList(),
    ) {
        fun recent(now: Instant) = lastRecorded?.let { Duration.between(it, now).toHours() < 24 } == true
        fun readiness(now: Instant): String = when {
            closeRepeat -> "Krótki odstęp przed kolejną sesją"
            recent(now) -> "Niedawno trenowane • oceń zmęczenie"
            lastRecorded != null -> "Dłuższy odstęp • gotowość nieznana"
            else -> "Brak danych o obciążeniu"
        }
        fun elapsed(now: Instant): String = lastRecorded?.let { time ->
            val hours = Duration.between(time, now).toHours().coerceAtLeast(0)
            when {
                hours == 0L -> "mniej niż 1 h"
                hours < 24L -> "${hours} h"
                hours % 24L == 0L -> "${hours / 24} d"
                else -> "${hours / 24} d ${hours % 24} h"
            }
        } ?: "brak zapisu"
    }

    internal data class MapData(
        val rows: List<Row>,
        val nextPlan: SportPlan?,
        val hasUnmappedHistory: Boolean,
        val hasUnmappedPlan: Boolean,
        val now: Instant,
    ) {
        val recorded get() = rows.filter { it.lastRecorded != null }
        val closeRepeats get() = rows.filter { it.closeRepeat }
    }

    private fun date(value: String): LocalDate? = runCatching { LocalDate.parse(value) }.getOrNull()

    private fun validSet(name: String, reps: Int, kg: Double) =
        name.isNotBlank() && reps in 1..1000 && kg.isFinite() && kg in 0.0..2000.0

    private fun validDone(e: WorkoutEntry) = e.done && validSet(e.exercise, e.reps, e.kg)

    fun build(data: SportsData, workouts: List<WorkoutSession>, today: LocalDate,
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): MapData {
        val nowMillis = now.toEpochMilli()
        val firstDay = today.minusDays(13)
        val recent = RecordedStrengthHistory.rows(data.sets, workouts, today, now, firstDay.minusDays(1))
            .filter { entry ->
                if (entry.time <= 0L) return@filter false
                val recordedDay = Instant.ofEpochMilli(entry.time).atZone(zone).toLocalDate()
                // A late journal save is not proof of an exercise timestamp. A completed
                // workout can span midnight, so its known end time remains valid.
                recordedDay in firstDay..today && (entry.sessionId != null || recordedDay == entry.day)
            }
            .groupBy { TrainingMapSupport.groupFor(it.exercise) }
        val unmapped = TrainingMapGroup.UNKNOWN in recent
        val observed = recent.filterKeys { it != TrainingMapGroup.UNKNOWN }
        val completed = workouts.filter { w ->
            w.started > 0L && w.ended >= w.started && w.ended <= nowMillis &&
                date(w.date)?.let { it <= today } == true && w.entries.any(::validDone)
        }.sortedByDescending { it.ended }.distinctBy { it.id }

        val active = workouts.filter { w ->
            w.started in 1L..nowMillis && w.ended == 0L && date(w.date)?.let { it <= today } == true
        }
        val nextPlan = data.plans.asSequence().filter { plan ->
            !plan.rest && plan.exercises.any { it.name.isNotBlank() && it.sets > 0 && it.reps > 0 } &&
                date(plan.date)?.let { it >= today } == true
        }.sortedBy { it.date }.firstOrNull { plan ->
            MangoWorkoutInsights.plannedStatus(plan, data, completed + active) == "◷ Zaplanowany"
        }
        val planDate = nextPlan?.date?.let(::date)
        val nextGroups = nextPlan?.exercises.orEmpty().filter { it.sets > 0 && it.reps > 0 && it.name.isNotBlank() }
            .map { TrainingMapSupport.groupFor(it.name) }.toSet()
        val basic = TrainingMapGroup.values().filterNot {
            it in setOf(TrainingMapGroup.UNKNOWN, TrainingMapGroup.WHOLE_BODY, TrainingMapGroup.ARMS)
        }.toSet()
        // Broad library categories are displayed when used without inventing individual muscles.
        val visibleGroups = basic + observed.keys + (nextGroups - TrainingMapGroup.UNKNOWN)
        val rows = visibleGroups.map { group ->
            val history = observed[group].orEmpty()
            val latestTime = history.maxOfOrNull { it.time }
            val last = latestTime?.let(Instant::ofEpochMilli)
            val latest = history.filter { it.time == latestTime }
            val next = group in nextGroups
            // Plans know the calendar day, not an exact start hour. A repeated category on
            // the same/next calendar day is a cue to consider fatigue, never a "48h rule".
            val close = next && last != null && planDate != null &&
                planDate <= last.atZone(zone).toLocalDate().plusDays(1)
            Row(group, last, next, close, history.size, latest.size,
                latest.mapNotNull { it.sessionTitle }.distinct().singleOrNull(),
                latest.map { it.exercise }.distinct().take(4))
        }.sortedWith(compareByDescending<Row> { it.closeRepeat }
            .thenByDescending { it.lastRecorded }.thenByDescending { it.inNextPlan }.thenBy { it.group.ordinal })
        return MapData(rows, nextPlan, unmapped, TrainingMapGroup.UNKNOWN in nextGroups, now)
    }
}
