package com.example.sleep

import java.net.URLEncoder

/** Search topics, not a fixed catalogue of videos. No media is fetched or played by FITMango. */
internal enum class MangoRelaxSource(val label: String) {
    MEDITATION("Medytacje"), STORY("Słuchowiska"), NATURE("Natura"), OFFLINE("Offline")
}

internal data class MangoRelaxSearch(
    val id: String, val source: MangoRelaxSource, val title: String, val hint: String, val query: String
) {
    val url: String get() = "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8")
}

/** A manually verified creator video or channel. Links do not download or embed its audio. */
internal data class MangoRelaxRecommendation(
    val id: String, val source: MangoRelaxSource, val title: String,
    val hint: String, val url: String
)

internal object MangoRelaxYoutubeSupport {
    val recommendations = listOf(
        MangoRelaxRecommendation("wake_video", MangoRelaxSource.MEDITATION,
            "Zaśnij po przebudzeniu", "Chodź na słówko • Grzegorz Borowski • wersja bez muzyki",
            "https://www.youtube.com/watch?v=o6gPmP20WrM"),
        MangoRelaxRecommendation("calm_video", MangoRelaxSource.MEDITATION,
            "Wycisz umysł, bądź tu i teraz", "Chodź na słówko • wersja bez muzyki",
            "https://www.youtube.com/watch?v=zYtEkZalKd4"),
        MangoRelaxRecommendation("wolne_lektury", MangoRelaxSource.STORY,
            "Wolne Lektury", "Oficjalny kanał fundacji • audiobooki czytane przez lektorów",
            "https://www.youtube.com/c/WolneLekturyYT")
    )

    fun recommended(source: MangoRelaxSource): List<MangoRelaxRecommendation> =
        recommendations.filter { it.source == source }

    val topics = listOf(
        MangoRelaxSearch("evening", MangoRelaxSource.MEDITATION, "Medytacja na zasypianie", "Krótka • szukaj 10–15 min", "medytacja prowadzona na sen po polsku 10 15 minut głos bez muzyki"),
        MangoRelaxSearch("body_scan", MangoRelaxSource.MEDITATION, "Skanowanie ciała", "Rozluźnienie • szukaj 20 min", "skanowanie ciała medytacja prowadzona po polsku 20 minut bez muzyki"),
        MangoRelaxSearch("thoughts", MangoRelaxSource.MEDITATION, "Wyciszenie gonitwy myśli", "Wieczór • szukaj 15–20 min", "medytacja prowadzona gonitwa myśli wieczór po polsku 15 20 minut bez muzyki"),
        MangoRelaxSearch("muscles", MangoRelaxSource.MEDITATION, "Relaks mięśni po treningu", "Spokojna sesja • szukaj 15 min", "relaksacja mięśni Jacobsona prowadzona po polsku 15 minut bez muzyki"),
        MangoRelaxSearch("breath", MangoRelaxSource.MEDITATION, "Spokojny oddech", "Krótka • szukaj 5–10 min", "spokojny naturalny oddech medytacja prowadzona po polsku bez muzyki 5 10 minut"),
        MangoRelaxSearch("long", MangoRelaxSource.MEDITATION, "Dłuższa medytacja wieczorna", "Szukaj 30–45 min", "długa medytacja prowadzona wieczorna po polsku 30 45 minut bez muzyki"),
        MangoRelaxSearch("bedtime", MangoRelaxSource.STORY, "Opowieści na dobranoc", "Po polsku • szukaj 20–30 min", "opowieści do snu dla dorosłych po polsku czytane przez lektora bez muzyki 30 minut"),
        MangoRelaxSearch("travel", MangoRelaxSource.STORY, "Spokojne podróże", "Lektor • opowieści o miejscach", "spokojne opowieści podróżnicze na dobranoc po polsku lektor bez muzyki"),
        MangoRelaxSearch("radio", MangoRelaxSource.STORY, "Słuchowiska radiowe", "Polskie głosy • spokojne historie", "polskie radio spokojne słuchowisko dla dorosłych opowiadanie bez muzyki"),
        MangoRelaxSearch("nature_story", MangoRelaxSource.STORY, "Historie z natury", "Las, góry, morze • lektor", "opowiadania do snu o naturze po polsku czytane przez lektora bez muzyki"),
        MangoRelaxSearch("short_story", MangoRelaxSource.STORY, "Krótkie opowiadania", "Szukaj 10–15 min", "krótkie spokojne opowiadania czytane na dobranoc dla dorosłych po polsku 10 15 minut bez muzyki"),
        MangoRelaxSearch("audiobook", MangoRelaxSource.STORY, "Dłuższa opowieść", "Szukaj 45–60 min", "spokojne opowiadanie na dobranoc audiobook dla dorosłych po polsku lektor 60 minut bez muzyki"),
        MangoRelaxSearch("window", MangoRelaxSource.NATURE, "Prawdziwy deszcz na szybie", "Nagrania natury • bez muzyki", "rain on window natural sound recording no music no talking"),
        MangoRelaxSearch("fire", MangoRelaxSource.NATURE, "Trzaskający kominek", "Ogień • bez muzyki", "real fireplace crackling fire natural sounds no music no talking"),
        MangoRelaxSearch("forest", MangoRelaxSource.NATURE, "Las i śpiew ptaków", "Poranek w lesie • bez muzyki", "forest birds natural field recording no music no talking"),
        MangoRelaxSearch("river", MangoRelaxSource.NATURE, "Górski strumień", "Płynąca woda • bez muzyki", "mountain stream flowing water natural field recording no music no talking"),
        MangoRelaxSearch("waves", MangoRelaxSource.NATURE, "Fale na plaży", "Spokojne morze • bez muzyki", "gentle ocean waves beach natural sound recording no music no talking"),
        MangoRelaxSearch("wind", MangoRelaxSource.NATURE, "Szelest liści", "Wiatr w drzewach • bez muzyki", "wind leaves rustling natural field recording no music no talking"),
        MangoRelaxSearch("night", MangoRelaxSource.NATURE, "Nocne świerszcze", "Nagrania nocą • bez muzyki", "night crickets field recording natural sounds no music no talking")
    )

    fun forSource(source: MangoRelaxSource): List<MangoRelaxSearch> = topics.filter { it.source == source }
}
