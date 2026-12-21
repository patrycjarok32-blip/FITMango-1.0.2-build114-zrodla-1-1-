package com.example.viewmodel

/** An optional, unrecorded cooldown; it never creates a workout or changes the strength log. */
internal object PostStrengthTreadmill {
    data class Stage(val name: String, val minutes: Int, val cue: String, val speed: String, val incline: String = "0%") {
        val settings get() = "$speed km/h • Nachylenie: $incline"
    }
    enum class Focus { LOWER_OR_FULL, UPPER, UNKNOWN }
    enum class Variant(val label: String, val reason: String) {
        LOWER("Spokojny marsz po nogach", "Zapisany trening obejmował nogi, pośladki lub całe ciało."),
        UPPER_STEADY("Spokojny marsz po treningu góry", "Zapisana ocena wysiłku to 6–7/10. Dziś bez nachylenia."),
        UPPER("Marsz po treningu góry", "Zapisano trening góry ciała z oceną wysiłku 1–5/10."),
        HARD("Regeneracyjny marsz po intensywnym treningu", "Zapisana ocena wysiłku to co najmniej 8/10."),
        EASY("Spokojny marsz", "Brakuje pewnych danych o partiach ciała lub odczuwanym wysiłku.")
    }

    data class Plan(val variant: Variant, val stages: List<Stage>) {
        fun stageAt(elapsed: Long): Stage? {
            var end = 0L
            return stages.firstOrNull { stage ->
                end += stage.minutes * 60_000L
                elapsed.coerceAtLeast(0L) < end
            }
        }
        fun withInclineLimit(percent: Int): Plan {
            if (percent !in inclineLimits) return this
            return copy(stages = stages.mapIndexed { index, stage ->
                if (index != 1) stage else stage.copy(
                    incline = "do $percent%",
                    speed = "2–3",
                    cue = "Zacznij na płasko i zwiększaj nachylenie stopniowo, tylko jeśli możesz swobodnie rozmawiać. Po ciężkiej sesji zostań na 0%.",
                )
            })
        }

        fun recentChange(elapsed: Long): Stage? {
            val current = stageAt(elapsed) ?: return null
            val previous = stageAt((elapsed - changeNoticeMillis).coerceAtLeast(0L))
            return current.takeIf { previous != null && previous.settings != current.settings }
        }
    }

    val inclineLimits = 1..12
    const val changeNoticeMillis = 30_000L
    const val totalMillis = 20 * 60_000L

    fun suggest(focus: Focus, effort: Int): Plan {
        val variant = when {
            effort in 8..10 -> Variant.HARD
            focus == Focus.LOWER_OR_FULL -> Variant.LOWER
            focus == Focus.UPPER && effort in 6..7 -> Variant.UPPER_STEADY
            focus == Focus.UPPER && effort in 1..5 -> Variant.UPPER
            else -> Variant.EASY
        }
        val upper = variant == Variant.UPPER || variant == Variant.UPPER_STEADY
        val gentleLowerIncline = variant == Variant.LOWER && effort in 1..5
        val cue = when (variant) {
            Variant.UPPER -> "Jeśli czujesz się dobrze, wybierz: trochę szybciej na płasko albo 1–2% przy dotychczasowym tempie. Marsz ma pozwalać na swobodną rozmowę."
            Variant.UPPER_STEADY -> "Zostań na płaskiej bieżni. Utrzymuj tempo, przy którym możesz swobodnie rozmawiać."
            Variant.LOWER -> if (gentleLowerIncline) "Jeśli nogi nie są zmęczone, możesz ustawić 1% bez przyspieszania. W przeciwnym razie zostań na 0%." else "Zostań na płaskiej bieżni. Idź spokojnie, bez zwiększania tempa ani nachylenia."
            Variant.HARD -> "Wybierz płaską bieżnię i bardzo spokojne tempo. Jeśli potrzebujesz odpoczynku, pomiń marsz."
            Variant.EASY -> "Zostań na płaskiej bieżni i idź w wygodnym tempie, przy którym swobodnie rozmawiasz."
        }
        val speed = when (variant) {
            Variant.UPPER -> "3,5–4,5"
            Variant.UPPER_STEADY -> "3–4"
            Variant.LOWER, Variant.EASY -> "2,5–3,5"
            Variant.HARD -> "2–3"
        }
        return Plan(variant, listOf(
            Stage("Rozgrzewka", if (upper) 4 else 5, "Zacznij od bardzo spokojnego marszu na płaskiej bieżni.", "2–3"),
            Stage("Marsz", if (upper) 12 else 10, cue, speed,
                when {
                    variant == Variant.UPPER -> "0% lub 1–2%"
                    gentleLowerIncline -> "0% lub 1%"
                    else -> "0%"
                }),
            Stage("Schłodzenie", if (upper) 4 else 5, "Wróć na płaską bieżnię i stopniowo zwolnij.", "1,5–2,5")
        ))
    }

    fun shouldOffer(justSavedId: String?, workout: WorkoutSession): Boolean =
        justSavedId == workout.id && workout.ended > 0L && workout.entries.any { it.done }

    fun progress(elapsed: Long): Float = elapsed.coerceIn(0L, totalMillis).toFloat() / totalMillis

    fun formatTime(milliseconds: Long, roundUp: Boolean = false): String {
        val seconds = (milliseconds.coerceIn(0L, totalMillis) + if (roundUp) 999L else 0L) / 1_000L
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    fun elapsed(accumulated: Long, startedAt: Long, now: Long): Long =
        (accumulated.coerceIn(0L, totalMillis) +
            if (startedAt >= 0L && now >= startedAt) (now - startedAt).coerceAtMost(totalMillis) else 0L)
            .coerceAtMost(totalMillis)
}
