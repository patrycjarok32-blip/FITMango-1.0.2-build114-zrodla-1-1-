package com.example.viewmodel

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale

/** A deliberately narrow comparison of saved strength work, not a fatigue score or diagnosis.
 * Four distinct dates reduce sensitivity to an exceptional result or a single bad day.
 * No extrapolation to a one-repetition maximum, no change to the user's plan. */
internal object StrengthPerformanceTrend {
    data class Decline(val exercise: String, val referenceReps: Int, val previousReps: Int,
        val latestReps: Int, val latestDay: LocalDate, val recentHighEffort: Boolean) {
        val evidence: String
            get() = "$exercise: $referenceReps → $previousReps → $latestReps powt. przy tych samych ciężarach i liczbie serii."
    }

    private fun key(name: String) = name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")
    private val lighterLabel = Regex("""\b(?:deload\w*|taper\w*|recovery|regenerac\w*|lżejsz\w*|odciąż\w*|odpocz\w*|lekki\w*|light)\b""",
        RegexOption.IGNORE_CASE)

    private data class Exercise(val label: String, val rows: List<WorkoutEntry>) {
        val weights = rows.map { it.kg }
        val reps = rows.sumOf { it.reps }
        val reserve = rows.mapNotNull { it.rir }.takeIf { it.size == rows.size }?.average()
        val nearLimit = rows.any { it.rir?.let { reserve -> reserve in 0..1 } == true }
    }
    private data class Sample(val day: LocalDate, val session: WorkoutSession,
        val exercises: Map<String, Exercise>, val matchedPlan: SportPlan?)

    private fun sample(workout: WorkoutSession, day: LocalDate, plans: List<SportPlan>): Sample? {
        if (lighterLabel.containsMatchIn(workout.title) || workout.entries.isEmpty()) return null
        // Do not mistake a removed/unfinished set or exercise for lost strength.
        if (workout.entries.any { !it.done || it.exercise.isBlank() || it.number !in 1..12 ||
                    !it.kg.isFinite() || it.kg !in 0.0..2000.0 || it.reps !in 1..100 }) return null
        val groups = workout.entries.groupBy { key(it.exercise) }
        val exercises = groups.mapValues { (_, rows) ->
            val sorted = rows.sortedBy { it.number }
            if (sorted.map { it.number } != (1..sorted.size).toList()) return null
            Exercise(rows.first().exercise, sorted)
        }
        val matches = plans.filter { plan -> plan.date == day.toString() &&
            if (workout.plannedSessionId.isNotBlank()) plan.sessionId == workout.plannedSessionId
            else key(plan.title) == key(workout.title) }
        if (matches.size > 1) return null
        val plan = matches.singleOrNull()
        if (plan != null && (plan.rest || lighterLabel.containsMatchIn(plan.title + " " + plan.description) ||
                key(plan.title) != key(workout.title))) return null
        // A historical target is only comparable if it describes exactly the recorded
        // routine (including exercise order and sets); never infer a target from today's plan.
        if (plan != null && (plan.exercises.map { key(it.name) } != exercises.keys.toList() ||
                plan.exercises.any { it.sets != exercises[key(it.name)]?.rows?.size ||
                    it.reps !in 1..100 })) return null
        return Sample(day, workout, exercises, plan)
    }

    fun declines(data: SportsData, today: LocalDate, workouts: List<WorkoutSession>,
        now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): List<Decline> {
        val dated = workouts.asSequence().filter {
            it.id.isNotBlank() && it.title.isNotBlank() && it.started > 0L &&
                it.ended > it.started && it.ended <= now.toEpochMilli()
        }.distinctBy { it.id }.mapNotNull {
            val day = runCatching { LocalDate.parse(it.date) }.getOrNull() ?: return@mapNotNull null
            if (Instant.ofEpochMilli(it.started).atZone(zone).toLocalDate() != day ||
                day !in today.minusDays(42)..today) null else day to it
        }.toList()
        return dated.groupBy { key(it.second.title) }.values.flatMap { routine ->
            val lastFour = routine.sortedByDescending { it.second.ended }.take(4).reversed()
            if (lastFour.size != 4 || lastFour.map { it.first }.distinct().size != 4 ||
                lastFour.last().first < today.minusDays(7) ||
                lastFour[2].first < today.minusDays(14)) return@flatMap emptyList()
            val samples = lastFour.map { (day, workout) -> sample(workout, day, data.plans) }
            if (samples.any { it == null }) return@flatMap emptyList()
            val four = samples.filterNotNull()
            val first = four.first()
            val names = first.exercises.keys.toList()
            // Changed exercises, order, number of sets, or loading in the routine make
            // the performance comparison ambiguous, even if one exercise stayed the same.
            if (four.any { it.exercises.keys.toList() != names || names.any { name ->
                    it.exercises.getValue(name).weights != first.exercises.getValue(name).weights
                } }) return@flatMap emptyList()
            val knownPlans = four.mapNotNull { it.matchedPlan }
            val signature = knownPlans.map { it.exercises.map { exercise -> exercise.reps to exercise.restSeconds } }
            if (signature.distinct().size > 1) return@flatMap emptyList()
            val targets = knownPlans.firstOrNull()?.exercises?.associate { key(it.name) to it.reps }.orEmpty()
            names.mapNotNull { name ->
                val exercise = four.map { it.exercises.getValue(name) }
                if (exercise[0].weights.none { it > 0.0 }) return@mapNotNull null
                val earlier = exercise.take(2)
                val recent = exercise.drop(2)
                val reference = earlier.minOf { it.reps }
                val oldMaximum = earlier.maxOf { it.reps }
                // The first two results must themselves be stable. Both later results must
                // be substantially lower (at least 10% and 2 total reps), not improving.
                if (reference < oldMaximum * 0.90 || recent.any {
                        it.reps > reference * 0.90 || reference - it.reps < 2
                    } || recent[1].reps > recent[0].reps) return@mapNotNull null
                val reportedEffortsBefore = four.take(2).map { it.session.effort }.filter { it in 1..10 }
                val effortReduced = reportedEffortsBefore.isNotEmpty() && four.drop(2).any {
                    it.session.effort in 1..10 && it.session.effort <= reportedEffortsBefore.minOrNull()!! - 2
                }
                val baselineReserve = earlier.mapNotNull { it.reserve }.minOrNull()
                if (effortReduced || recent.any { row ->
                        row.reserve?.let { it >= 4 || (baselineReserve != null && it >= baselineReserve + 2) } == true
                    }) return@mapNotNull null
                val recentHighEffort = four.drop(2).zip(recent).all { (workout, set) ->
                    workout.session.effort in 8..10 || set.nearLimit
                }
                if (knownPlans.size == 4) {
                    // Fewer reps but still reaching an unchanged goal can be an intentional
                    // pacing choice; don't call it a performance drop.
                    val target = targets[name] ?: return@mapNotNull null
                    if (earlier.any { row -> row.rows.any { it.reps < target } } ||
                        recent.any { row -> row.rows.none { it.reps < target } }) return@mapNotNull null
                } else if (!recentHighEffort) {
                    // Older histories may not have retained historical plans. Only compare
                    // those with two concrete high-effort observations, not guessed targets.
                    return@mapNotNull null
                }
                // If any retained plan explicitly says the recent result met its target,
                // do not flag it even when older target data are incomplete.
                if (four.drop(2).zip(recent).any { (sample, row) ->
                        val plannedReps = sample.matchedPlan?.exercises?.firstOrNull { key(it.name) == name }?.reps
                        plannedReps != null && row.rows.all { it.reps >= plannedReps }
                    }) return@mapNotNull null
                Decline(exercise.last().label, reference, recent[0].reps, recent[1].reps,
                    four.last().day, recentHighEffort)
            }
        }.sortedWith(compareByDescending<Decline> { it.latestDay }
            .thenByDescending { it.referenceReps - it.latestReps }.thenBy { it.exercise })
    }
}
