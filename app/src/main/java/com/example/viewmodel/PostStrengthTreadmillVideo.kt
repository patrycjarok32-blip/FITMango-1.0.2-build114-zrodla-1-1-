package com.example.viewmodel

/** Curated public videos; selection is local and shares no workout data with YouTube. */
internal object PostStrengthTreadmillVideo {
    data class Film(val id: String, val title: String, val cue: String) {
        val url get() = "https://www.youtube.com/watch?v=$id"
    }

    private val recovery = Film(
        "0lTovDFe-VA", "15 min · spacer po plaży",
        "Trasa bez narzuconego tempa. Ustaw 1% i idź spokojnie albo pomiń marsz, jeśli potrzebujesz odpoczynku.",
    )
    private val legs = Film(
        "AvldXHS4_WE", "15 min · spacer przez las i plażę",
        "Spokojna trasa po nogach. Na bieżni zostań przy 1% i dobierz wygodne tempo.",
    )
    private val steady = Film(
        "TSTrFpCBBNk", "20 min · marsz z prowadzeniem (IBX Running)",
        "Film zmienia tempo bez podjazdów. Zostań przy 1% i pomiń przyspieszenie, jeśli jest za szybkie.",
    )
    private val hills = Film(
        "JHkYIqhKQYE", "20 min · marsz z podjazdami (Treadchic)",
        "Wybierz marsz, bez biegu i bez ciężarków. Na filmie są podjazdy do 4%; po tej sesji zostań maksymalnie przy 3%.",
    )

    fun select(focus: PostStrengthTreadmill.Focus, effort: Int): Film = when {
        effort !in 1..7 || focus == PostStrengthTreadmill.Focus.UNKNOWN -> recovery
        focus == PostStrengthTreadmill.Focus.LOWER_OR_FULL -> legs
        effort <= 3 -> hills
        else -> steady
    }
}
