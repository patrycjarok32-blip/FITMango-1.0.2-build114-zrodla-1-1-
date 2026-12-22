package com.example.viewmodel

/** An optional, unrecorded cooldown; it never creates a workout or changes the strength log. */
internal object PostStrengthTreadmill {
    data class Stage(val name: String, val minutes: Int, val cue: String, val speed: String, val incline: String = "1%") {
        val settings get() = "$speed km/h • Nachylenie: $incline"
    }
    enum class Focus { LOWER_OR_FULL, UPPER, UNKNOWN }
    enum class Variant(val label: String, val reason: String) {
        LOWER("Spokojny marsz po nogach", "Zapisany trening obejmował nogi, pośladki lub całe ciało."),
        UPPER_STEADY("Spokojny marsz po treningu góry", "Zapisana ocena wysiłku to 6–7/10. Dziś najniższe ustawienie."),
        UPPER("Marsz po treningu góry", "Zapisano trening góry ciała z oceną wysiłku 1–5/10."),
        HARD("Regeneracyjny marsz po intensywnym treningu", "Zapisana ocena wysiłku to co najmniej 8/10."),
        EASY("Spokojny marsz", "Brakuje pewnych danych o partiach ciała lub odczuwanym wysiłku.")
    }

    data class Plan(val variant: Variant, val stages: List<Stage>) {
        data class Step(val stage: Stage, val endsAt: Long, val next: Stage?)

        fun stepAt(elapsed: Long): Step? {
            var end = 0L
            for ((index, stage) in stages.withIndex()) {
                end += stage.minutes * 60_000L
                if (elapsed.coerceAtLeast(0L) < end) return Step(stage, end, stages.getOrNull(index + 1))
            }
            return null
        }

        fun stageAt(elapsed: Long): Stage? = stepAt(elapsed)?.stage
        val maximumIncline: Int get() = stages.maxOfOrNull {
            it.incline.removeSuffix("%").toIntOrNull() ?: inclineLimits.first
        } ?: inclineLimits.first

        // The limit caps the selected guide without raising intensity or replacing intervals.
        fun withInclineLimit(percent: Int): Plan {
            if (percent !in inclineLimits) return this
            return copy(stages = stages.map { stage ->
                val proposed = stage.incline.removeSuffix("%").toIntOrNull() ?: inclineLimits.first
                if (proposed <= percent) stage else stage.copy(incline = "$percent%",
                    cue = "Ustaw najwyżej $percent%. W razie zmęczenia zmniejsz nachylenie do 1%.")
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
        val suggestedIncline = when {
            variant == Variant.UPPER && effort in 1..3 -> 2
            else -> inclineLimits.first
        }
        val cue = when (variant) {
            Variant.UPPER -> if (suggestedIncline > inclineLimits.first) "Jeśli czujesz się dobrze, ustaw $suggestedIncline% bez przyspieszania. W razie zmęczenia wróć do 1%." else "Zostań przy 1% i idź w tempie rozmowy."
            Variant.UPPER_STEADY -> "Zostań przy 1%. Utrzymuj tempo, przy którym możesz swobodnie rozmawiać."
            Variant.LOWER -> "Zostań przy 1%. Idź spokojnie, bez zwiększania tempa ani nachylenia."
            Variant.HARD -> "Ustaw 1% i wybierz bardzo spokojne tempo. Jeśli potrzebujesz odpoczynku, pomiń marsz."
            Variant.EASY -> "Zostań przy 1% i idź w wygodnym tempie, przy którym swobodnie rozmawiasz."
        }
        val speed = when (variant) {
            Variant.UPPER -> "2,5–3,5"
            Variant.UPPER_STEADY -> "3–4"
            Variant.LOWER, Variant.EASY -> "2,5–3,5"
            Variant.HARD -> "2–3"
        }
        return Plan(variant, listOf(
            Stage("Rozgrzewka", if (upper) 4 else 5, "Zacznij spokojnym marszem przy 1%.", "2–3"),
            Stage("Marsz", if (upper) 12 else 10, cue, speed, "$suggestedIncline%"),
            Stage("Schłodzenie", if (upper) 4 else 5, "Wróć do 1% i stopniowo zwolnij.", "1,5–2,5")
        ))
    }

    /** Follow-along walking: choose the whole sequence before starting, never change the treadmill. */
    fun suggestGuided(focus: Focus, effort: Int): Plan {
        val base = suggest(focus, effort)
        val (warmup, walk, cooldown) = base.stages
        val easyUpper = base.variant == Variant.UPPER
        val hill = if (effort in 1..3) "2%" else "1%"
        val peak = if (effort in 1..3) "3%" else "2%"
        val comfortable = "Idź tak, żeby móc swobodnie rozmawiać."
        val intervals = if (easyUpper) listOf(
            Stage("Wejście", 3, "Podnieś nachylenie tylko, jeśli czujesz się dobrze. Nie przyspieszaj.", "2–3", hill),
            Stage("Spokojny odcinek", 2, comfortable, "2–3"),
            Stage("Druga górka", 3, "Jeśli nogi są zmęczone, zostań przy 1%.", "2–3", peak),
            Stage("Marsz po górce", 4, comfortable, "2,5–3"),
        ) else {
            val block = (walk.minutes - 2) / 2
            val gentle = base.variant == Variant.HARD || base.variant == Variant.EASY ||
                (base.variant == Variant.LOWER && effort !in 1..5)
            val steadySpeed = if (gentle) "2–2,5" else "2,5–3"
            listOf(
                Stage("Pierwszy marsz", block, comfortable, steadySpeed),
                Stage("Wolniejszy odcinek", 2, "Zwolnij, żeby odpocząć.", "1,5–2"),
                Stage("Drugi marsz", block, comfortable, steadySpeed),
            )
        }
        val intro = if (base.variant == Variant.HARD) warmup.copy(
            cue = "Jeśli potrzebujesz odpoczynku po siłowym, możesz pominąć marsz."
        ) else warmup
        return base.copy(stages = listOf(intro) + intervals + cooldown)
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
