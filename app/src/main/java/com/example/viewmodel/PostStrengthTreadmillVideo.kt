package com.example.viewmodel

/** Public, curated alternatives; selection is local and no session details go to YouTube. */
internal object PostStrengthTreadmillVideo {
    data class Film(val id: String, val title: String, val cue: String) {
        val url get() = "https://www.youtube.com/watch?v=$id"
        fun cueForPlan(plan: PostStrengthTreadmill.Plan): String = cue
            .replace("Nie przekraczaj 3%", "Nie przekraczaj ${plan.maximumIncline}%")
            .let { if (plan.maximumIncline > 1) it.replace("Zostań przy 1%.", "Nie przekraczaj ${plan.maximumIncline}%.") else it }
    }

    private val recoveryCue = "Trasa bez narzuconego tempa. Zostań przy 1% i idź spokojnie albo pomiń marsz."
    private val legsCue = "Nie kopiuj nachylenia trasy. Zostań przy 1% i idź w wygodnym tempie."
    private val steadyCue = "Zostań przy 1%. Jeśli prowadząca przyspiesza, możesz utrzymać własne tempo."
    private val hillsCue = "Tylko marsz, bez ciężarków. Nie przekraczaj 3%, nawet gdy film proponuje więcej."

    private val recovery = listOf(
        Film("0lTovDFe-VA", "15 min · spacer po plaży", recoveryCue),
        Film("6UcSmZDUPVQ", "20 min · spacer wśród zieleni", recoveryCue),
        Film("fYnA10VmUhA", "Wirtualny spacer · las Olympic", "$recoveryCue Wystarczy pierwsze 15–20 minut."),
    )
    private val legs = listOf(
        Film("AvldXHS4_WE", "15 min · spacer przez las i plażę", legsCue),
        Film("8dJ6cG8QH4U", "15 min · spacer w Queensland", legsCue),
        Film("478TeAxm12g", "Wirtualny spacer · jesienny las", "$legsCue Wystarczy pierwsze 15–20 minut."),
    )
    private val steady = listOf(
        Film("TSTrFpCBBNk", "20 min · marsz z prowadzeniem (IBX Running)", steadyCue),
        Film("odFf2WLrO9I", "20 min · marsz w przerwie (Treadchic)", "$steadyCue Pomiń podjazdy z filmu."),
        Film("2hz_ymmNCpc", "Marsz z prowadzeniem · Walking Pad (IBX Running)", "$steadyCue Możesz skończyć po 15–20 minutach."),
    )
    private val hills = listOf(
        Film("JHkYIqhKQYE", "20 min · marsz z podjazdami (Treadchic)", "$hillsCue Pomiń bieg, jeśli się pojawi."),
        Film("fhCGjUu7LLc", "20 min · marsz lub bieg (Treadchic)", "$hillsCue Wybierz wariant marszu."),
        Film("wwuAnUxPIP0", "20 min · marsz po górkach (IBX Running)", "$hillsCue Nie zwiększaj nachylenia z każdym podjazdem, jeśli czujesz zmęczenie."),
    )

    private fun pool(focus: PostStrengthTreadmill.Focus, effort: Int): List<Film> = when {
        effort !in 1..7 || focus == PostStrengthTreadmill.Focus.UNKNOWN -> recovery
        focus == PostStrengthTreadmill.Focus.LOWER_OR_FULL -> legs
        effort <= 3 -> hills
        else -> steady
    }

    fun select(focus: PostStrengthTreadmill.Focus, effort: Int): Film = pool(focus, effort).first()

    /** A stable rotation per group, based on prior saved strength sessions, not screen opens. */
    fun selectForSession(
        current: WorkoutSession,
        history: List<WorkoutSession>,
        focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus,
    ): Film {
        val choices = pool(focusOf(current), current.effort)
        val previousCount = history.asSequence()
            .filter { it.id != current.id && it.ended > 0L && it.entries.any { entry -> entry.done } }
            .filter { it.ended < current.ended || (it.ended == current.ended && it.id < current.id) }
            .distinctBy { it.id }
            .count { pool(focusOf(it), it.effort) === choices }
        return choices[previousCount % choices.size]
    }
}
