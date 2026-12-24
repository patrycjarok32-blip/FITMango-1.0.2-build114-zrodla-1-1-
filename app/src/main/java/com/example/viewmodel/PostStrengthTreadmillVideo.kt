package com.example.viewmodel

/** Public, curated alternatives; selection is local and no session details go to YouTube. */
internal object PostStrengthTreadmillVideo {
    data class Film(val id: String, val title: String, val cue: String) {
        val url get() = "https://www.youtube.com/watch?v=$id"
        fun cueForPlan(plan: PostStrengthTreadmill.Plan): String =
            "$cue Nie przekraczaj ${plan.maximumIncline}%. Wybierz tempo swobodnej rozmowy; pomiń bieg i ciężarki. " +
                "Przy zmęczeniu zwolnij lub zakończ. Film może podawać prędkość w mph, nie km/h."
    }

    // Instructor-led classes checked against creator descriptions and official class pages.
    private val brittany = Film("Br1cFpHWIRM", "20 min · marsz i odpoczynek (Sunny • Brittany)",
        "Prowadzenie: marsz na zmianę ze spokojniejszym odcinkiem.")
    private val lunch = Film("odFf2WLrO9I", "20 min + schłodzenie · marsz z trenerką (TreadChic)",
        "Prowadzenie: łagodne podjazdy. Zmniejsz je do limitu aplikacji.")
    private val sydney = Film("tBNqEwcvYjU", "20 min · zmiany tempa (Sunny • Sydney)",
        "Prowadzenie: naprzemienny marsz. Zamiast szybkich odcinków idź w swoim tempie.")
    private val flat = Film("TSTrFpCBBNk", "Ok. 20 min · marsz bez podjazdów (IBX Running)",
        "Prowadzenie: marsz z odcinkami szybszymi i wolniejszymi. Szybsze odcinki są opcjonalne.")
    private val james = Film("uHTpEIAgkZw", "20 min · marsz interwałowy (Sunny • James)",
        "Prowadzenie: zmiany tempa; mocne odcinki zastąp komfortowym marszem.")
    private val mara = Film("vdsaHSr1H_E", "20 min · interwały nachylenia (Sunny • Mara)",
        "Prowadzenie: podjazdy i odpoczynek. Ustaw mniejsze nachylenie niż na filmie.")
    private val rachael = Film("_yyudi89oe0", "20 min · marsz po górkach (IBX • Rachael)",
        "Prowadzenie: podjazdy z trenerką. Dostosuj nachylenie do limitu aplikacji.")
    private val example = Film("j8zGSB43fAI", "20 min · marsz/bieg (TreadChic) — wybierz marsz",
        "Prowadzenie: odcinki marszu i biegu. Zamień każdy bieg na marsz.")
    private val incline = Film("24pKwdm3PfQ", "20 min · zmiany nachylenia (TreadChic)",
        "Prowadzenie: marsz z podjazdami. Nie kopiuj wysokich nachyleń ani dodatkowych ćwiczeń.")

    // Overlap is intentional. No scenic walks. Higher-incline videos are excluded after heavy,
    // unrated, unknown-focus or lower-body workouts.
    private val recovery = listOf(brittany, lunch, flat)
    private val legs = listOf(lunch, brittany, sydney, flat)
    private val steady = listOf(sydney, flat, james, lunch)
    private val hills = listOf(rachael, lunch, mara, example, incline)

    private fun pool(focus: PostStrengthTreadmill.Focus, effort: Int): List<Film> = when {
        effort !in 1..7 || focus == PostStrengthTreadmill.Focus.UNKNOWN -> recovery
        focus == PostStrengthTreadmill.Focus.LOWER_OR_FULL -> legs
        effort <= 3 -> hills
        else -> steady
    }

    fun select(focus: PostStrengthTreadmill.Focus, effort: Int): Film = pool(focus, effort).first()

    /** Stable rotation; other suggestions stay in the same intensity group. */
    fun choicesForSession(
        current: WorkoutSession,
        history: List<WorkoutSession>,
        focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus,
    ): List<Film> {
        val choices = pool(focusOf(current), current.effort)
        val previousCount = history.asSequence()
            .filter { it.id != current.id && it.ended > 0L && it.entries.any { entry -> entry.done } }
            .filter { it.ended < current.ended || (it.ended == current.ended && it.id < current.id) }
            .distinctBy { it.id }
            .count { pool(focusOf(it), it.effort) === choices }
        val offset = previousCount % choices.size
        return choices.drop(offset) + choices.take(offset)
    }
    fun selectForSession(current: WorkoutSession, history: List<WorkoutSession>,
                         focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus): Film =
        choicesForSession(current, history, focusOf).first()
}
