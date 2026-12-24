package com.example.viewmodel

/** Public, curated alternatives; selection is local. The optional search uses only generic class keywords. */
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

    private val intervalBeginner = Film("nYeDVELkWao", "20 min · łagodne interwały (TreadChic)",
        "Prowadzenie: zmiany tempa i nachylenia. Ogranicz podjazdy do limitu aplikacji.")
    private val kaleigh = Film("P60arPLei6Q", "20 min · interwały marszu (Kaleigh • TRG)",
        "Prowadzenie: krótkie szybsze odcinki i odpoczynek. Zostań w wygodnym tempie.")
    private val introIncline = Film("HO4Qok-i844", "20 min + rozgrzewka i schłodzenie · podjazdy (Sunny • Sydney)",
        "Prowadzenie: kolejne grupy interwałów. Ustaw mniejsze nachylenie niż w filmie.")
    private val inclineWalk = Film("yWLJhLKywW0", "20 min + rozgrzewka i schłodzenie · podjazdy (TreadChic)",
        "Prowadzenie: marsz z podjazdami; ogranicz nachylenie do sugestii aplikacji.")
    private val easyZone = Film("PwKT4hUJSQc", "Film 30 min · spokojny marsz (Sunny • Sydney)",
        "Prowadzenie: marsz w równym tempie. Wybierz pierwsze ok. 15 min, potem 5 min spokojnego schłodzenia.")
    private val shortIncline = Film("e4-eeyn3yzo", "15 min · marsz z podjazdami (Sunny • Eloisa)",
        "Prowadzenie: krótka sesja marszu; jeśli chcesz, zakończ pięcioma minutami spokojnego schłodzenia.")
    private val walkRunHills = Film("qOsYWnbDBEc", "20 min · marsz/bieg z nachyleniem (TreadChic)",
        "Prowadzenie: odcinki marszu i biegu. Zamiast biegu wybierz marsz.")
    private val walkJog = Film("knGgBWtfrvs", "Ok. 20 min · marsz/trucht (IBX • Rachael)",
        "Prowadzenie: marsz i lekki trucht. Zamień trucht na marsz.")
    private val walkRun = Film("qR4BTLwSKMs", "20 min · interwały dla początkujących (IBX • Rachael)",
        "Prowadzenie: marsz i bieg. W każdym odcinku pozostań przy marszu.")
    private val walkingBlocks = Film("l0CFbOeFB8I", "Film 26 min · bloki marszu (IBX • Rachael)",
        "Prowadzenie: dwa bloki marszu z przerwą. Wybierz ok. 15 min, potem 5 min spokojnego schłodzenia.")
    private val hillsLong = Film("Nqwvb_2fZ8o", "Film 30 min · marsz z podjazdami (TreadChic)",
        "Prowadzenie: marsz z podjazdami. Wybierz ok. 15 min, potem 5 min spokojnego schłodzenia.")

    // Overlap is intentional. No scenic walks. Higher-incline videos are excluded after heavy,
    // unrated, unknown-focus or lower-body workouts.
    private val recovery = listOf(brittany, lunch, flat, easyZone, intervalBeginner, kaleigh)
    private val legs = listOf(lunch, brittany, sydney, flat, intervalBeginner, easyZone, kaleigh)
    private val steady = listOf(sydney, flat, james, lunch, kaleigh, intervalBeginner, easyZone, brittany, walkJog, walkRun)
    private val hills = listOf(rachael, lunch, mara, example, incline, intervalBeginner, introIncline, inclineWalk, shortIncline, walkRunHills, walkingBlocks, hillsLong, walkJog, walkRun)

    private fun pool(focus: PostStrengthTreadmill.Focus, effort: Int): List<Film> = when {
        effort !in 1..7 || focus == PostStrengthTreadmill.Focus.UNKNOWN -> recovery
        focus == PostStrengthTreadmill.Focus.LOWER_OR_FULL -> legs
        effort <= 3 -> hills
        else -> steady
    }

    val catalogSize: Int get() = (recovery + legs + steady + hills).distinctBy { it.id }.size

    /** An explicit extra search, not a claim that individual search results are vetted.
     * Only broad walking-class keywords are shared; no session details or personal data. */
    fun searchUrl(focus: PostStrengthTreadmill.Focus, effort: Int): String {
        val query = when (pool(focus, effort)) {
            recovery, legs -> "20 minute easy treadmill walking workout follow along trainer no running no incline"
            hills -> "20 minute beginner incline treadmill walking follow along trainer no running"
            else -> "20 minute low impact treadmill walking intervals follow along trainer no running"
        }
        return "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, "UTF-8")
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
