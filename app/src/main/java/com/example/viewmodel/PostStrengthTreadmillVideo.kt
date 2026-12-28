package com.example.viewmodel

import kotlin.math.abs

/**
 * Curated external treadmill sessions, not a prescription or device control.
 * Metadata transcribes the publicly available workout titles and creator descriptions only;
 * the workout's suggested settings are not necessarily appropriate after strength training.
 */
internal object PostStrengthTreadmillVideo {
    enum class Intensity(val label: String) {
        EASY("spokojny format"), INTERVALS("zmiany tempa"),
        GENTLE_HILLS("łagodne podjazdy"), HILLS("podjazdy"),
        CHALLENGING("mocne podjazdy")
    }
    data class Film(
        val id: String, val title: String, val cue: String,
        val minutes: Int = 20,
        val publishedMaxIncline: Int? = null,
        val intensity: Intensity = Intensity.INTERVALS,
    ) {
        val url get() = "https://www.youtube.com/watch?v=$id"
        val intensityLabel get() = intensity.label
        // The maximum shown on the film is verified when available. A direct match
        // here means the *incline ceiling and format* match, not that speed or effort does.
        fun isDirectMatch(plan: PostStrengthTreadmill.Plan): Boolean {
            val max = publishedMaxIncline ?: return false
            if (max > plan.maximumIncline) return false
            return when (intensity) {
                Intensity.EASY -> true
                Intensity.INTERVALS -> !conservative(plan)
                Intensity.GENTLE_HILLS -> !conservative(plan) && plan.maximumIncline > 1
                Intensity.HILLS -> plan.variant == PostStrengthTreadmill.Variant.UPPER && plan.maximumIncline > 2
                Intensity.CHALLENGING -> false
            }
        }

        fun fitLabelForPlan(plan: PostStrengthTreadmill.Plan): String {
            val cap = publishedMaxIncline
            val detail = when {
                cap == null -> "nachylenie filmu niepotwierdzone"
                cap == 0 -> "bez podjazdów"
                cap > plan.maximumIncline -> "film do $cap% — ogranicz do ${plan.maximumIncline}%"
                else -> "film do $cap%"
            }
            val status = if (isDirectMatch(plan)) "Pasuje zakresem" else "Własne tempo, dostosuj"
            return "$status • ${intensity.label} • $detail"
        }

        fun cueForPlan(plan: PostStrengthTreadmill.Plan): String {
            val duration = when {
                minutes > 20 -> " Film ma $minutes min: możesz wybrać ok. 15 min i 5 min spokojnego schłodzenia."
                minutes < 20 -> " Film ma $minutes min; nie musisz wydłużać marszu."
                else -> ""
            }
            val adaptation = if (!isDirectMatch(plan)) " To film do zmodyfikowania, nie kopiuj ustawień na ekranie." else ""
            return "$cue$duration$adaptation Nie przekraczaj ${plan.maximumIncline}%. Rozgrzewkę i schłodzenie wykonaj na 1%. " +
                "Wybierz tempo swobodnej rozmowy, bez biegu, ciężarków ani dodatkowych ćwiczeń na bieżni. " +
                "Jeśli się męczysz, zwolnij, zmniejsz nachylenie lub zakończ. Film może podawać prędkość w mph, nie km/h."
        }
    }

    // Existing verified trainer-led titles plus additional public descriptions:
    // M0P64m0SXH4 (TreadChic: 30 minute walk, fixed 1%); 74rlqDhPD2w (Sunny: Jared);
    // NHBpciio3ss & wuZ8yFrmNLA (IBX: Rachael); tokT1j9lhr4 & FpRdE5nhCzs (TreadChic);
    // xyeK6AbA6zY: https://sunnyhealthfitness.com/blogs/workouts/15-minute-pyramid-style-walking-workout
    // hnWpIRC0ZIE (Coach Pat); tVTX0fhT8Z8 (Fitscope: David).
    // A null peak means the public description did not specify a reliable maximum.
    // No scenic videos; no run/walk-only classes in the walking catalog.
    private val catalog = listOf(
        Film("M0P64m0SXH4", "30 min · marsz przy 1% (TreadChic)",
            "Prowadzenie: Marsz z utrzymaniem nachylenia 1% przez trening.", 30, 1, Intensity.EASY),
        Film("Br1cFpHWIRM", "20 min · marsz i odpoczynek (Sunny • Brittany)",
            "Prowadzenie: Naprzemienny marsz i odpoczynek.", 20, null, Intensity.EASY),
        Film("74rlqDhPD2w", "10 min · marsz z przerwami (Sunny • Jared)",
            "Prowadzenie: Krótki prowadzony marsz w stylu japońskich interwałów.", 10, null, Intensity.EASY),
        Film("odFf2WLrO9I", "20 min + schłodzenie · marsz (TreadChic)",
            "Prowadzenie: Marsz z podjazdami 1–3%.", 20, 3, Intensity.GENTLE_HILLS),
        Film("TSTrFpCBBNk", "Ok. 20 min · marsz bez podjazdów (IBX Running)",
            "Prowadzenie: Zmiany tempa i mocniejsze odcinki marszu, które możesz złagodzić.", 20, 0, Intensity.INTERVALS),
        Film("tBNqEwcvYjU", "20 min · zmiany tempa (Sunny • Sydney)",
            "Prowadzenie: Marsz z krótkimi i dłuższymi zmianami prędkości; szybkie odcinki zmniejsz.", 20, null, Intensity.INTERVALS),
        Film("uHTpEIAgkZw", "20 min · marsz interwałowy (Sunny • James)",
            "Prowadzenie: Zmiany tempa, w tym mocne odcinki; zamiast nich wybierz komfortowy marsz.", 20, null, Intensity.INTERVALS),
        Film("P60arPLei6Q", "20 min · interwały marszu (Kaleigh • TRG)",
            "Prowadzenie: Odcinki marszu na zmianę z odpoczynkiem.", 20, null, Intensity.INTERVALS),
        Film("l0CFbOeFB8I", "26 min · bloki marszu (IBX • Rachael)",
            "Prowadzenie: Dwa bloki marszu z przerwą.", 26, null, Intensity.INTERVALS),
        Film("hnWpIRC0ZIE", "15 min · marsz płaski i podjazd (Coach Pat)",
            "Prowadzenie: Pierwsza część płaska, potem podjazd; dobierz własne nachylenie.", 15, null, Intensity.GENTLE_HILLS),
        Film("nYeDVELkWao", "20 min · marsz 1–4% (TreadChic)",
            "Prowadzenie: Zmiany tempa i podjazdy.", 20, 4, Intensity.GENTLE_HILLS),
        Film("tokT1j9lhr4", "30 min · marsz po górkach (TreadChic)",
            "Prowadzenie: Podjazdy i odcinki o niższym nachyleniu; opis zawiera zakres 1–5% w jednym bloku.", 30, null, Intensity.HILLS),
        Film("NHBpciio3ss", "21 min · marsz po górkach (IBX • Rachael)",
            "Prowadzenie: Zmiany tempa i podjazdy ukierunkowane na nogi i pośladki.", 21, null, Intensity.HILLS),
        Film("_yyudi89oe0", "20 min · marsz po górkach (IBX • Rachael)",
            "Prowadzenie: Podjazdy z trenerką.", 20, null, Intensity.HILLS),
        Film("PwKT4hUJSQc", "30 min · marsz w równym rytmie (Sunny • Sydney)",
            "Prowadzenie: Marsz stopniowo przyspieszany; trenerka zwiększa również nachylenie, którego maksymalna wartość nie została podana.", 30, null, Intensity.HILLS),
        Film("wuZ8yFrmNLA", "25 min · energiczny marsz i podjazdy (IBX • Rachael)",
            "Prowadzenie: Marsz z mocniejszymi odcinkami i podjazdami.", 25, null, Intensity.HILLS),
        Film("xyeK6AbA6zY", "15 min · piramida marszu do 8% (Sunny • Jared)",
            "Prowadzenie: Rosnące i malejące podjazdy, tempo do własnego wyboru; pomiń opcjonalny trucht.", 15, 8, Intensity.HILLS),
        Film("vdsaHSr1H_E", "20 min · interwały nachylenia (Sunny • Mara)",
            "Prowadzenie: Podjazdy i odpoczynek; finał to 8% lub więcej, nie kopiuj tej intensywności.", 20, null, Intensity.HILLS),
        Film("HO4Qok-i844", "20 min + rozgrzewka i schłodzenie · podjazdy (Sunny • Sydney)",
            "Prowadzenie: Grupy interwałów z rosnącym nachyleniem.", 20, null, Intensity.HILLS),
        Film("24pKwdm3PfQ", "20 min · zmiany nachylenia (TreadChic)",
            "Prowadzenie: Marsz z podjazdami; pomiń wszelkie dodatkowe ćwiczenia.", 20, null, Intensity.HILLS),
        Film("yWLJhLKywW0", "20 min + rozgrzewka i schłodzenie · marsz 1–10% (TreadChic)",
            "Prowadzenie: Rosnące podjazdy wymagają wyraźnego ograniczenia po siłowym.", 20, 10, Intensity.CHALLENGING),
        Film("Nqwvb_2fZ8o", "30 min · marsz z podjazdami (TreadChic)",
            "Prowadzenie: Marsz z podjazdami, których maksymalnej wartości nie potwierdzono.", 30, null, Intensity.HILLS),
        Film("FpRdE5nhCzs", "35 min · marsz z podjazdami (TreadChic)",
            "Prowadzenie: Interwały z mocnymi podjazdami do 11%; wariant wymaga złagodzenia.", 35, 11, Intensity.CHALLENGING),
        Film("tVTX0fhT8Z8", "20 min · marsz z intensywną wspinaczką (Fitscope • David)",
            "Prowadzenie: Zaawansowany marsz z rosnącym tempem i nachyleniem. Nie naśladuj intensywności filmu.", 20, null, Intensity.CHALLENGING),
    )

    val catalogSize: Int get() = catalog.size

    private enum class Group { RECOVERY, LEGS, UPPER_STEADY, UPPER_LIGHT }

    private fun conservative(plan: PostStrengthTreadmill.Plan): Boolean =
        plan.maximumIncline <= 1 || plan.variant == PostStrengthTreadmill.Variant.HARD ||
            plan.variant == PostStrengthTreadmill.Variant.EASY

    private fun group(focus: PostStrengthTreadmill.Focus, effort: Int, recoveryCaution: Boolean,
                      plan: PostStrengthTreadmill.Plan? = null): Group = when {
        recoveryCaution || plan?.maximumIncline == 1 ||
            plan?.variant == PostStrengthTreadmill.Variant.HARD || plan?.variant == PostStrengthTreadmill.Variant.EASY -> Group.RECOVERY
        plan?.variant == PostStrengthTreadmill.Variant.LOWER -> Group.LEGS
        plan?.variant == PostStrengthTreadmill.Variant.UPPER_STEADY -> Group.UPPER_STEADY
        plan?.variant == PostStrengthTreadmill.Variant.UPPER ->
            if ((plan.maximumIncline >= 4 && effort in 1..3) || plan.maximumIncline >= 5) Group.UPPER_LIGHT else Group.UPPER_STEADY
        effort !in 1..7 || focus == PostStrengthTreadmill.Focus.UNKNOWN -> Group.RECOVERY
        focus == PostStrengthTreadmill.Focus.LOWER_OR_FULL -> Group.LEGS
        effort <= 3 -> Group.UPPER_LIGHT
        else -> Group.UPPER_STEADY
    }

    private fun compatibleFilms(group: Group, plan: PostStrengthTreadmill.Plan): List<Film> =
        catalog.filter { film ->
            when (film.intensity) {
                Intensity.EASY, Intensity.INTERVALS, Intensity.GENTLE_HILLS -> true
                Intensity.HILLS -> group == Group.UPPER_LIGHT || group == Group.UPPER_STEADY && plan.maximumIncline >= 4
                Intensity.CHALLENGING -> group == Group.UPPER_LIGHT && plan.maximumIncline >= 4
            }
        }

    private fun preference(group: Group, plan: PostStrengthTreadmill.Plan, film: Film): Int {
        val direct = if (film.isDirectMatch(plan)) 100 else 0
        val type = when (group) {
            Group.RECOVERY -> when (film.intensity) {
                Intensity.EASY -> 40; Intensity.INTERVALS -> 20; Intensity.GENTLE_HILLS -> 10; else -> 0
            }
            Group.LEGS -> when (film.intensity) {
                Intensity.EASY -> 40; Intensity.GENTLE_HILLS -> if (plan.maximumIncline > 1) 35 else 10
                Intensity.INTERVALS -> 20; else -> 0
            }
            Group.UPPER_STEADY -> when (film.intensity) {
                Intensity.INTERVALS -> 35; Intensity.GENTLE_HILLS -> 44; Intensity.EASY -> 30
                Intensity.HILLS -> 20; else -> 0
            }
            Group.UPPER_LIGHT -> when (film.intensity) {
                Intensity.GENTLE_HILLS -> 40; Intensity.HILLS -> 30; Intensity.INTERVALS -> 25
                Intensity.EASY -> 20; Intensity.CHALLENGING -> 0
            }
        }
        // Keep comparable profiles together. Prefer close to the planned peak only
        // when it is known, then shorter duration. Unknown maxima get no fit credit.
        val peakFit = film.publishedMaxIncline?.let { 6 - abs(plan.maximumIncline - it).coerceAtMost(6) } ?: 0
        val lengthFit = if (film.minutes in 15..25) 2 else 0
        return direct + type + peakFit + lengthFit
    }

    private fun ranked(group: Group, plan: PostStrengthTreadmill.Plan, previousCount: Int): List<Film> {
        // Rotate only equally ranked choices within each bucket. A recovery video
        // is never displaced by a challenging film solely because it is newer.
        return compatibleFilms(group, plan).groupBy { preference(group, plan, it) }
            .toSortedMap(compareByDescending<Int> { it }).values.flatMap { bucket ->
                val offset = previousCount % bucket.size
                bucket.drop(offset) + bucket.take(offset)
            }
    }

    /** Explicit external search uses generic walking keywords only; search results aren't vetted. */
    fun searchUrl(focus: PostStrengthTreadmill.Focus, effort: Int,
                  plan: PostStrengthTreadmill.Plan? = null, recoveryCaution: Boolean = false): String {
        val chosen = group(focus, effort, recoveryCaution, plan)
        val query = when {
            chosen == Group.RECOVERY || chosen == Group.LEGS || plan?.maximumIncline == 1 ->
                "20 minute easy treadmill walking workout follow along trainer no running no incline"
            chosen == Group.UPPER_LIGHT -> "20 minute beginner incline treadmill walking follow along trainer no running"
            else -> "20 minute low impact treadmill walking intervals follow along trainer no running"
        }
        return "https://www.youtube.com/results?search_query=" + java.net.URLEncoder.encode(query, "UTF-8")
    }

    fun select(focus: PostStrengthTreadmill.Focus, effort: Int): Film {
        val plan = PostStrengthTreadmill.suggestGuided(focus, effort)
        return ranked(group(focus, effort, false, plan), plan, 0).first()
    }

    fun choicesForSession(current: WorkoutSession, history: List<WorkoutSession>,
                          focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus): List<Film> =
        choicesForSession(current, history, focusOf, plan = null)

    fun choicesForSession(
        current: WorkoutSession,
        history: List<WorkoutSession>,
        focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus,
        plan: PostStrengthTreadmill.Plan?,
        recoveryCaution: Boolean = false,
    ): List<Film> {
        val focus = focusOf(current)
        val actual = plan ?: PostStrengthTreadmill.suggestGuided(focus, current.effort)
        val profile = group(focus, current.effort, recoveryCaution, actual)
        val previousCount = history.asSequence()
            .filter { it.id != current.id && it.ended > 0L && it.entries.any { entry -> entry.done } }
            .filter { it.ended < current.ended || (it.ended == current.ended && it.id < current.id) }
            .distinctBy { it.id }
            .count {
                val previousFocus = focusOf(it)
                val previousPlan = PostStrengthTreadmill.suggestGuided(previousFocus, it, emptyList(), null)
                group(previousFocus, it.effort, false, previousPlan) == profile
            }
        return ranked(profile, actual, previousCount)
    }
    fun selectForSession(current: WorkoutSession, history: List<WorkoutSession>,
                         focusOf: (WorkoutSession) -> PostStrengthTreadmill.Focus): Film =
        choicesForSession(current, history, focusOf).first()
}
