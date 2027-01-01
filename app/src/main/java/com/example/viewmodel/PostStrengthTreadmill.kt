package com.example.viewmodel

import java.util.Locale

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

    data class Plan(val variant: Variant, val stages: List<Stage>, val reason: String = variant.reason) {
        data class Step(val stage: Stage, val endsAt: Long, val next: Stage?)
        val durationMillis: Long get() = stages.sumOf { it.minutes * 60_000L }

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

    /**
     * Follow-along walking after weights. These are deliberately conservative guide
     * settings, not a measured intensity or a calculation of optimal fat loss.
     * Relative effort differs between people: use the talk test and reduce/skip if
     * needed (CDC, Measuring Physical Activity Intensity). Higher incline is not
     * automatically better for muscle or strength adaptations; do not add it just
     * to use the equipment's full range.
     */
    fun suggestGuided(focus: Focus, effort: Int): Plan =
        guided(focus, Evidence(effort = effort))

    /** A saved session's actual sets, not its title or the planned exercises, drive this guide. */
    fun suggestGuided(
        focus: Focus,
        workout: WorkoutSession,
        history: List<WorkoutSession> = emptyList(),
        recovery: SportRecoveryAssessment.Result? = null,
        lowerSets: Int = if (focus == Focus.LOWER_OR_FULL) workout.entries.count { it.done } else 0,
    ): Plan {
        val sets = if (workout.ended > 0L) validSets(workout) else emptyList()
        val rir = sets.mapNotNull { it.rir?.takeIf { value -> value in 0..5 } }
        val prior = history.asSequence()
            .filter { it.id != workout.id && it.started > 0L && it.ended >= it.started &&
                workout.started > 0L && it.ended < workout.started }
            .distinctBy { it.id }
            .map { it to validSets(it) }
            .filter { (_, entries) -> entries.isNotEmpty() &&
                exerciseNames(entries) == exerciseNames(sets) }
            .maxWithOrNull(compareBy<Pair<WorkoutSession, List<WorkoutEntry>>> { it.first.ended }
                .thenBy { it.first.id })
        // Compare external load only between sessions with the same exercises. Do
        // not treat kg across different routines or unknown/bodyweight load as fatigue.
        val currentVolume = WorkoutCompletionSupport.volume(sets)
        val pastVolume = prior?.second?.let(WorkoutCompletionSupport::volume)
        val comparableExternalLoad = prior?.second?.let { earlier ->
            // Require the same recorded external-load exercise categories; a transition
            // from bodyweight to a weighted set must not be treated as a comparable ratio.
            exerciseNames(earlier.filter { it.kg > 0 && !WorkoutCompletionSupport.timed(it.exercise) }) ==
                exerciseNames(sets.filter { it.kg > 0 && !WorkoutCompletionSupport.timed(it.exercise) })
        } == true
        val higherLoad = comparableExternalLoad && currentVolume != null && pastVolume != null && pastVolume > 0.0 &&
            currentVolume > pastVolume * 1.25
        val duration = if (workout.started > 0L && workout.ended >= workout.started)
            WorkoutSessionStore.activeDurationMillis(workout) else 0L
        return guided(focus, Evidence(
            effort = workout.effort,
            completedSets = sets.size,
            lowerSets = lowerSets.coerceIn(0, sets.size),
            nearFailure = rir.count { it <= 1 },
            knownReserve = rir.size,
            durationMillis = duration,
            higherLoad = higherLoad,
            recovery = recovery?.level ?: SportRecoveryAssessment.Level.LIMITED,
        ))
    }

    private data class Evidence(
        val effort: Int,
        val completedSets: Int = 0,
        val lowerSets: Int = 0,
        val nearFailure: Int = 0,
        val knownReserve: Int = 0,
        val durationMillis: Long = 0L,
        val higherLoad: Boolean = false,
        val recovery: SportRecoveryAssessment.Level = SportRecoveryAssessment.Level.LIMITED,
    )

    private fun validSets(workout: WorkoutSession): List<WorkoutEntry> = workout.entries.filter {
        it.done && it.exercise.isNotBlank() && it.reps in 1..1000 && it.kg.isFinite() && it.kg in 0.0..2000.0
    }

    private fun exerciseNames(entries: List<WorkoutEntry>): Set<String> = entries
        .map { it.exercise.trim().lowercase(Locale.ROOT) }.toSet()

    private fun guided(focus: Focus, evidence: Evidence): Plan {
        val effort = evidence.effort
        // These are conservative scheduling guardrails, not physiological thresholds.
        val recoveryCaution = evidence.recovery == SportRecoveryAssessment.Level.CAUTION
        val hard = recoveryCaution || effort in 8..10 ||
            evidence.nearFailure >= 4 || (focus == Focus.LOWER_OR_FULL && evidence.nearFailure >= 3) ||
            (evidence.completedSets >= 25 && evidence.durationMillis >= 90 * 60_000L)
        val moreDemanding = effort in 6..7 || evidence.higherLoad || evidence.nearFailure >= 2 ||
            evidence.completedSets >= 18 ||
            (evidence.completedSets >= 14 && evidence.durationMillis >= 75 * 60_000L)
        val lowerDemanding = moreDemanding || evidence.lowerSets >= 10 || evidence.nearFailure > 0
        val reportedLight = effort in 1..5
        val reserveLight = evidence.completedSets > 0 && evidence.nearFailure == 0 &&
            evidence.knownReserve >= (evidence.completedSets + 1) / 2
        val recoveryObserved = evidence.recovery == SportRecoveryAssessment.Level.NO_CLEAR_WARNING
        val lightUpper = focus == Focus.UPPER && !hard && !moreDemanding &&
            recoveryObserved && (reportedLight || reserveLight)
        val peak = when {
            hard -> 1
            focus == Focus.UNKNOWN -> 2
            focus == Focus.LOWER_OR_FULL -> if (!lowerDemanding && reportedLight && recoveryObserved) 3 else 2
            moreDemanding -> 3
            lightUpper -> if (effort in 1..3 && evidence.completedSets in 1..12) 6 else 5
            reportedLight -> 4
            else -> 3
        }
        val hill = when {
            peak <= 2 -> 1
            peak <= 4 -> 2
            else -> 3
        }
        val variant = when {
            hard -> Variant.HARD
            focus == Focus.LOWER_OR_FULL -> Variant.LOWER
            focus == Focus.UPPER && moreDemanding -> Variant.UPPER_STEADY
            focus == Focus.UPPER -> Variant.UPPER
            else -> Variant.EASY
        }
        val reason = buildList {
            add(when (focus) {
                Focus.LOWER_OR_FULL -> "Nogi/pośladki lub całe ciało"
                Focus.UPPER -> "Góra ciała"
                Focus.UNKNOWN -> "Niepewna partia ciała"
            })
            if (evidence.completedSets > 0) add("${evidence.completedSets} ukończonych serii" +
                if (focus == Focus.LOWER_OR_FULL && evidence.lowerSets > 0) " (dół: ${evidence.lowerSets})" else "")
            add(if (effort in 1..10) "wysiłek $effort/10" else "brak oceny wysiłku")
            if (evidence.nearFailure > 0) add("serie blisko końca zapasu: ${evidence.nearFailure}")
            if (evidence.higherLoad) add("większa objętość niż w porównywalnej sesji")
            if (recoveryCaution) add("sygnał słabszej regeneracji")
            else if (!recoveryObserved) add("brak pełnych danych o regeneracji")
        }.joinToString(" • ") + "."
        val upper = focus == Focus.UPPER && !hard
        val warmup = Stage("Rozgrzewka", if (upper) 4 else 5,
            if (hard) "Spokojny marsz przy 1%; odpoczynek też jest dobrym wyborem." else "Zacznij spokojnym marszem przy 1%.",
            if (hard) "1,5–2,5" else "2–3")
        val cooldown = Stage("Schłodzenie", if (upper) 4 else 5, "Wróć do 1% i stopniowo zwolnij.", "1,5–2,5")
        fun conditional(incline: Int): String = if (incline == 1) "Idź swobodnie, bez zadyszki."
            else "Jeśli możesz swobodnie rozmawiać, ustaw $incline% bez przyspieszania. W razie zmęczenia wróć do 1%."
        val stages = if (upper) listOf(
            Stage("Wejście", 3, conditional(hill), "2,5–3", "$hill%"),
            Stage("Spokojny odcinek", 2, "Wróć do 1%; odzyskaj swobodny oddech.", "2–2,5"),
            Stage("Druga górka", 3, conditional(peak), "2–3", "$peak%"),
            Stage("Marsz po górce", 4, "Zmniejsz nachylenie i idź w wygodnym tempie.", "2,5–3"),
        ) else listOf(
            Stage("Pierwszy marsz", 4, conditional(hill), if (hard) "2–2,5" else "2,5–3", "$hill%"),
            Stage("Wolniejszy odcinek", 2, "Zwolnij, żeby odpocząć.", "1,5–2"),
            Stage("Drugi marsz", 4, conditional(peak), if (hard) "2–2,5" else "2–3", "$peak%"),
        )
        return Plan(variant, listOf(warmup) + stages + cooldown, reason)
    }

    fun shouldOffer(justSavedId: String?, workout: WorkoutSession): Boolean =
        justSavedId == workout.id && workout.ended > 0L && workout.entries.any { it.done }

    fun progress(elapsed: Long, duration: Long = totalMillis): Float =
        elapsed.coerceIn(0L, duration.coerceAtLeast(1L)).toFloat() / duration.coerceAtLeast(1L)

    fun formatTime(milliseconds: Long, roundUp: Boolean = false, duration: Long = totalMillis): String {
        val seconds = (milliseconds.coerceIn(0L, duration.coerceAtLeast(1L)) + if (roundUp) 999L else 0L) / 1_000L
        return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
    }

    fun elapsed(accumulated: Long, startedAt: Long, now: Long, duration: Long = totalMillis): Long =
        (accumulated.coerceIn(0L, duration.coerceAtLeast(1L)) +
            if (startedAt >= 0L && now >= startedAt) (now - startedAt).coerceAtMost(duration.coerceAtLeast(1L)) else 0L)
            .coerceAtMost(duration.coerceAtLeast(1L))
}
