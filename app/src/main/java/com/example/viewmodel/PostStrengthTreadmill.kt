package com.example.viewmodel

/** An optional, unrecorded cooldown; it never creates a workout or changes the strength log. */
internal object PostStrengthTreadmill {
    data class Stage(val name: String, val minutes: Int, val cue: String)

    val stages = listOf(
        Stage("Rozgrzewka", 4, "Zacznij od bardzo spokojnego marszu na płaskiej bieżni."),
        Stage("Marsz", 12, "Idź wygodnym tempem, przy którym możesz swobodnie rozmawiać."),
        Stage("Schłodzenie", 4, "Stopniowo zwolnij i dokończ spokojnym marszem."),
    )
    val totalMillis = stages.sumOf(Stage::minutes) * 60_000L

    fun shouldOffer(justSavedId: String?, workout: WorkoutSession): Boolean =
        justSavedId == workout.id && workout.ended > 0L && workout.entries.any { it.done }

    fun elapsed(accumulated: Long, startedAt: Long, now: Long): Long =
        (accumulated.coerceIn(0L, totalMillis) +
            if (startedAt >= 0L && now >= startedAt) (now - startedAt).coerceAtMost(totalMillis) else 0L)
            .coerceAtMost(totalMillis)

    fun stageAt(elapsed: Long): Stage? {
        var start = 0L
        return stages.firstOrNull { stage ->
            start += stage.minutes * 60_000L
            elapsed.coerceAtLeast(0L) < start
        }
    }
}
