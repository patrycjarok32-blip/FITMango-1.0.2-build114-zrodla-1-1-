package com.example.viewmodel

import java.time.LocalDate

internal data class MangoRewardMilestone(val icon: String, val title: String, val sessions: Int)
internal data class MangoLegacyBadges(val regularity: Boolean, val strength: Boolean)

internal object MangoRewardProgress {
    val milestones = listOf(
        MangoRewardMilestone("🌱", "Pierwszy trening", 1),
        MangoRewardMilestone("💪", "10 treningów", 10),
        MangoRewardMilestone("🏆", "20 treningów", 20),
        MangoRewardMilestone("⭐", "50 treningów", 50),
        MangoRewardMilestone("👑", "100 treningów", 100),
    )

    /**
     * Compare actual earned badge identities, not counters changing during screen load,
     * imports, or wardrobe selection.
     */
    fun badgeTitles(data: SportsData, workouts: List<WorkoutSession>, challenges: List<VideoChallenge>,
        today: LocalDate): Map<String, String> = buildMap {
        val finished = workouts.filter { it.ended > 0L }
        milestones.filter { it.sessions <= finished.size }.forEach { put("workouts:${it.sessions}", it.title) }
        PlanAchievementSupport.awards(data, workouts, challenges).forEach { put(it.id, it.title) }
        val legacy = legacyStrengthBadges(finished, today)
        if (legacy.regularity) put("legacy:regularity", "Regularność")
        if (legacy.strength) put("legacy:strength", "Progres siłowy")
    }

    fun newBadgeTitles(before: Map<String, String>, after: Map<String, String>): List<String> =
        after.filterKeys { it !in before }.values.toList()

    fun pointsToNextLevel(points: Int): Int = 100 - points.coerceAtLeast(0) % 100

    fun nextOutfit(state: MangoRewardState): MangoReward? =
        MangoRewardShop.catalog.firstOrNull { it.price > 0 && it.id !in state.purchased }

    fun missingFor(reward: MangoReward, balance: Int): Int =
        (reward.price - balance.coerceAtLeast(0)).coerceAtLeast(0)

    fun nextMilestone(finishedCount: Int): MangoRewardMilestone? =
        milestones.firstOrNull { finishedCount < it.sessions }

    fun activityHighlights(facts: List<CompletedSportFact>): List<String> {
        val kinds = facts.map { it.kind }.toSet()
        return listOfNotNull(
            "siła".takeIf { CompletedSportKind.STRENGTH in kinds },
            "bieganie".takeIf { kinds.any { it.isRun } },
            "rower".takeIf { CompletedSportKind.CYCLING in kinds },
            "mobilność".takeIf { CompletedSportKind.MOBILITY in kinds },
            "spacery".takeIf { CompletedSportKind.WALK in kinds },
            "cardio".takeIf { CompletedSportKind.CARDIO in kinds },
            "inny ruch".takeIf { CompletedSportKind.OTHER in kinds },
        )
    }

    // Keep the existing badge criteria. Unlike the old screen, a completed week does not
    // stop counting on Monday. Both badges are derived from the saved training history.
    fun legacyStrengthBadges(finished: List<WorkoutSession>, today: LocalDate): MangoLegacyBadges {
        val regularity = finished.asSequence()
            .mapNotNull { runCatching { LocalDate.parse(it.date) }.getOrNull() }
            .filter { it <= today }
            .groupingBy { TrainingRhythmSupport.startOfWeek(it) }
            .eachCount().values.any { it >= 3 }
        val strength = finished.flatMap { it.entries }
            .filter { it.done && it.kg > 0.0 }
            .groupBy { it.exercise.trim().lowercase() }
            .any { (_, sets) -> sets.size > 1 && sets.maxOf { it.kg } > sets.minOf { it.kg } }
        return MangoLegacyBadges(regularity, strength)
    }
}
