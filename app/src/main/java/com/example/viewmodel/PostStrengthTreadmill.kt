package com.example.viewmodel

/** An optional, unrecorded cooldown; it never creates a workout or changes the strength log. */
internal object PostStrengthTreadmill {
    data class Stage(val name: String, val minutes: Int, val cue: String)
    enum class Focus { LOWER_OR_FULL, UPPER, UNKNOWN }
    enum class Variant(val label: String, val reason: String) {
        LOWER("Spokojny marsz po nogach", "Zapisany trening obejmował nogi, pośladki lub całe ciało."),
        UPPER("Marsz po treningu góry", "Zapisano ćwiczenia góry ciała bez serii na nogi."),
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
    }

    const val totalMillis = 20 * 60_000L

    fun suggest(focus: Focus, effort: Int): Plan {
        val variant = when {
            effort in 8..10 -> Variant.HARD
            focus == Focus.LOWER_OR_FULL -> Variant.LOWER
            focus == Focus.UPPER && effort in 1..7 -> Variant.UPPER
            else -> Variant.EASY
        }
        val upper = variant == Variant.UPPER
        val cue = when (variant) {
            Variant.UPPER -> "Jeśli czujesz się dobrze, lekko przyspiesz albo ustaw niewielkie nachylenie (do 2%). Wybierz jedną zmianę i zachowaj tempo rozmowy."
            Variant.LOWER -> "Zostań na płaskiej bieżni. Idź spokojnie, bez zwiększania tempa ani nachylenia."
            Variant.HARD -> "Wybierz płaską bieżnię i bardzo spokojne tempo. Jeśli potrzebujesz odpoczynku, pomiń marsz."
            Variant.EASY -> "Zostań na płaskiej bieżni i idź w wygodnym tempie, przy którym swobodnie rozmawiasz."
        }
        return Plan(variant, listOf(
            Stage("Rozgrzewka", if (upper) 4 else 5, "Zacznij od bardzo spokojnego marszu na płaskiej bieżni."),
            Stage("Marsz", if (upper) 12 else 10, cue),
            Stage("Schłodzenie", if (upper) 4 else 5, "Wróć na płaską bieżnię i stopniowo zwolnij.")
        ))
    }

    fun shouldOffer(justSavedId: String?, workout: WorkoutSession): Boolean =
        justSavedId == workout.id && workout.ended > 0L && workout.entries.any { it.done }

    fun elapsed(accumulated: Long, startedAt: Long, now: Long): Long =
        (accumulated.coerceIn(0L, totalMillis) +
            if (startedAt >= 0L && now >= startedAt) (now - startedAt).coerceAtMost(totalMillis) else 0L)
            .coerceAtMost(totalMillis)
}
