package com.example.viewmodel

import java.time.Instant

internal data class SportWatchSync(
    val lastRead: Instant?,
    val latest: SportSession?,
    val matchedPlan: SportPlan?,
    val canLink: Boolean,
    val target: PlannedActivityMatching.LinkTarget? = null,
)

internal object SportWatchSyncSupport {
    fun build(data: SportsData, workouts: List<WorkoutSession>, now: Instant = Instant.now()): SportWatchSync {
        // Only updated is assigned when reading exercise sessions succeeds. healthUpdated is
        // independent (steps/sleep). Never infer a sync time from the activity's timestamp.
        val lastRead = data.updated.takeIf { it > 0L }?.let(Instant::ofEpochMilli)?.takeIf { it <= now }
        val imported = data.history.filterNot(ActivityRecoverySupport::manual).filter { record ->
            val start = runCatching { Instant.parse(record.start) }.getOrNull()
            val end = runCatching { Instant.parse(record.end) }.getOrNull()
            start != null && end != null && end > start && end <= now
        }
        val latest = ActivityRecoverySupport.unique(imported).maxByOrNull { Instant.parse(it.start) }
        val matched = latest?.let { PlannedActivityMatching.planForRecord(it, data) }
        val target = latest?.let { PlannedActivityMatching.targetForRecord(it, data, workouts) }
        return SportWatchSync(lastRead, latest, matched,
            latest != null && target == null && PlannedActivityMatching.linkTargets(latest, data, workouts).isNotEmpty(), target)
    }
}
