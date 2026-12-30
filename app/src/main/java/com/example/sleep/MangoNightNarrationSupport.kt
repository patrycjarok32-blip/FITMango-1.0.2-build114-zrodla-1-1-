package com.example.sleep

import android.speech.tts.Voice

internal data class MangoNarrationSegment(val text: String, val pauseAfterMillis: Long = 3_000L)
internal enum class MangoNarrationCategory(val label: String) {
    GUIDED("Prowadzone wyciszenie"), STORY("Opowieści na dobranoc")
}

/** Original Polish scripts stored locally. No recordings, model calls or external content. */
internal enum class MangoNarration(val title: String, val category: MangoNarrationCategory,
    val description: String, val segments: List<MangoNarrationSegment>) {
    MUSCLES("Rozluźnienie po treningu", MangoNarrationCategory.GUIDED, "Łagodne odpuszczanie napięcia, bez dodatkowego treningu.", listOf(
        MangoNarrationSegment("Ułóż się wygodnie. Nie musisz już niczego ćwiczyć ani poprawiać. Jeśli jakiś ruch powoduje ból, pomiń go. Możesz przez cały czas spokojnie leżeć.", 6000),
        MangoNarrationSegment("Zauważ, gdzie opierają się twoje pięty. Pozwól stopom odpocząć. Rozluźnij palce, jeśli jest to przyjemne. Nie napinaj mięśni na siłę.", 8000),
        MangoNarrationSegment("Przenieś uwagę na łydki i uda. Pozwól, żeby nogi ciężej opadły na podłoże. Nie musisz zmieniać ich ułożenia.", 10000),
        MangoNarrationSegment("Opuść barki tylko tyle, ile jest wygodne. Poczuj podparcie pleców. Dłonie mogą swobodnie spoczywać, a palce nie muszą niczego trzymać.", 10000),
        MangoNarrationSegment("Jeśli chcesz, rozluźnij szczękę i czoło. Pozwól oddechowi płynąć w swoim rytmie. Nie zatrzymuj go i nie próbuj oddychać głębiej niż zwykle.", 10000),
        MangoNarrationSegment("Trening jest już za tobą. Odpoczynek nie jest kolejnym zadaniem do wykonania. Zostań w wygodnej pozycji albo zakończ tę sesję, kiedy chcesz.", 5000)
    )),
    BODY_SCAN("Skan ciała", MangoNarrationCategory.GUIDED, "Uwaga na kolejne części ciała, bez oceniania.", listOf(
        MangoNarrationSegment("Znajdź podparcie dla ciała. Możesz mieć oczy otwarte albo zamknięte. Zauważ powierzchnię, na której odpoczywasz.", 7000),
        MangoNarrationSegment("Zacznij od stóp. Poczuj temperaturę lub kontakt z materiałem. Jeśli niczego szczególnego nie czujesz, to też jest w porządku.", 10000),
        MangoNarrationSegment("Przenieś uwagę na nogi, a potem biodra. Nie próbuj zmieniać odczuć. Po prostu zauważ je przez chwilę.", 10000),
        MangoNarrationSegment("Zauważ brzuch i klatkę piersiową. Oddech może być taki, jaki jest. Jeśli skupienie na oddechu jest nieprzyjemne, wróć do odczucia podparcia.", 12000),
        MangoNarrationSegment("Przenieś uwagę na dłonie, ramiona i barki. Później na kark, policzki i czoło. Pozwól oczom odpocząć.", 10000),
        MangoNarrationSegment("Na koniec zauważ całe ciało. Nie trzeba nic osiągać. Jeżeli myśli wracają, możesz spokojnie zauważyć podłoże i dźwięki wokół.", 6000)
    )),
    BREATH("Spokojny oddech", MangoNarrationCategory.GUIDED, "Bez wstrzymywania oddechu i bez wymuszonego rytmu.", listOf(
        MangoNarrationSegment("Zostań w wygodnym miejscu. Rozluźnij dłonie. Nie musisz dopasowywać oddechu do mojego głosu. Jeśli poczujesz dyskomfort, zakończ ćwiczenie.", 6000),
        MangoNarrationSegment("Zauważ jeden zwyczajny wdech i wydech. Nie zmieniaj głębokości. Pozwól oddechowi robić to, co robi sam.", 12000),
        MangoNarrationSegment("Możesz poczuć powietrze przy nosie albo ruch brzucha. Wybierz to, co jest dla ciebie naturalne. Jeśli wolisz, posłuchaj cichego otoczenia.", 12000),
        MangoNarrationSegment("Kiedy pojawi się myśl o jutrze, nie musisz jej rozwiązywać. Wróć na chwilę do podparcia ciała albo do spokojnego oddechu.", 12000),
        MangoNarrationSegment("Jeszcze chwila bez pośpiechu. Możesz odpocząć w ciszy. Nie ma żadnego rytmu do zaliczenia.", 12000),
        MangoNarrationSegment("Zakończ, kiedy czujesz się gotowa. Możesz po prostu zostać w wygodnej pozycji.", 5000)
    )),
    LANTERN("Latarnia nad zatoką", MangoNarrationCategory.STORY, "Cicha zatoka i światło przesuwające się po wodzie.", listOf(
        MangoNarrationSegment("Na końcu piaszczystej ścieżki stała niewielka latarnia. Za nią zaczynała się spokojna zatoka. Tego wieczoru woda była gładka, a niebo miało kolor granatu. Na brzegu leżały jasne kamienie, zaokrąglone przez wiele spokojnych przypływów.", 5000),
        MangoNarrationSegment("W oknie latarni paliło się ciepłe światło. Na drewnianym stole stał kubek i zamknięta książka. Nikt nie musiał dziś kończyć rozdziału. Wiatr poruszał cienką zasłoną, ale w środku było przytulnie.", 5000),
        MangoNarrationSegment("Ścieżka prowadziła dalej, wzdłuż małych wydm. Między trawami leżały pojedyncze muszelki. W oddali widać było cienką linię horyzontu. Każda następna fala zostawiała na piasku delikatny, srebrzysty ślad.", 6000),
        MangoNarrationSegment("Gdy zapadał zmrok, światło latarni powoli przesuwało się po powierzchni zatoki. Łódka przy pomoście kołysała się bardzo nieznacznie. Jej lina była bezpiecznie przywiązana, a woda nie spieszyła się nigdzie.", 6000),
        MangoNarrationSegment("Na niebie pojawiła się pierwsza gwiazda, potem druga. Książka nadal czekała na stole. Wieczór mógł się skończyć bez żadnego kolejnego zadania. W zatoce wystarczał rytm fal i ciepło małego okna.", 6000)
    )),
    GARDEN("Ogród po deszczu", MangoNarrationCategory.STORY, "Wieczorny ogród pełen cichych szczegółów.", listOf(
        MangoNarrationSegment("Po deszczu ogród wyglądał, jakby ktoś delikatnie odświeżył wszystkie jego kolory. Liście ziół błyszczały od drobnych kropli. Kamienna ścieżka pachniała ziemią, a przy płocie kołysały się wysokie trawy.", 5000),
        MangoNarrationSegment("W rogu ogrodu stała drewniana ławka. Obok rosła stara jabłoń. Pod nią leżał miękki koc, przygotowany na spokojne wieczory. Gałęzie tworzyły nad ławką zielony dach.", 5000),
        MangoNarrationSegment("Krople powoli spływały z liści na ziemię. W płytkiej misce przy ścieżce woda układała się w małe okręgi. Nic nie wymagało troski ani uwagi. Wszystkie rośliny dostały już tyle deszczu, ile potrzebowały tego dnia.", 6000),
        MangoNarrationSegment("Nad ogrodem przesunęła się ostatnia jasna chmura. Wieczorne światło stało się coraz cieplejsze. Na werandzie zapalono małą lampę, a za szybą czekała spokojna cisza.", 5000),
        MangoNarrationSegment("Można było zostawić ścieżkę i ławkę dokładnie tak, jak były. Ogród odpoczywał. Jutro jego liście znów miały się poruszać, ale tej nocy wystarczał wilgotny zapach ziemi i powolny szum trawy.", 6000)
    )),
    MOUNTAIN("Domek pod gwiazdami", MangoNarrationCategory.STORY, "Spokojny wieczór wysoko nad doliną.", listOf(
        MangoNarrationSegment("Na łagodnym zboczu, tuż nad łąką, stał mały drewniany domek. Z jego okna było widać ciemniejące góry. Powietrze było czyste, a ostatnie światło dnia zatrzymało się na najwyższych szczytach.", 5000),
        MangoNarrationSegment("W środku wszystko miało swoje miejsce. Na półce stały dwa kubki, obok nich ciepły pled. Na parapecie leżał gładki kamień znaleziony kiedyś przy strumieniu. Można było patrzeć na niego bez żadnej szczególnej myśli.", 5000),
        MangoNarrationSegment("W dolinie pojawiały się odległe światełka. Ścieżka przed domkiem była pusta. Z daleka dochodził tylko cichy szum wody, która płynęła swoim zwykłym korytem między kamieniami.", 6000),
        MangoNarrationSegment("Niebo z granatowego robiło się coraz ciemniejsze. Nad grzbietem gór powoli zapaliły się gwiazdy. Domek nie potrzebował więcej światła. Ciepło drewna i miękki materiał pledu wystarczały na ten wieczór.", 6000),
        MangoNarrationSegment("Jutro dolina znów rozjaśni się od słońca. Teraz można zostawić wszystkie plany za drzwiami. Góry i strumień będą tam nadal, spokojne, kiedy nadejdzie kolejny poranek.", 6000)
    ));
}

/** Never ask a cloud voice or an engine's automatic language fallback to speak. */
internal object MangoNarrationSupport {
    fun offlinePolishVoice(voices: Collection<Voice>): Voice? = voices
        .filter { it.locale.language.equals("pl", ignoreCase = true) &&
            !it.isNetworkConnectionRequired && "notInstalled" !in it.features.orEmpty() }
        .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.name }).firstOrNull()
}

internal object MangoNightSupport {
    fun goodnight(favorite: MangoSleepPreset): MangoSleepPreset =
        if (favorite.mix.hasSound() || favorite.breathing) favorite
        else favorite.copy(mix = MangoRelaxScene.QUIET.mix)

    fun awakening(minutes: Int): MangoSleepPreset {
        require(minutes == 10 || minutes == 15)
        return MangoSleepPreset(MangoSoundMix(rain = 0f, pink = .18f, brown = .14f),
            timerMinutes = minutes, fadeMinutes = 3, breathing = false)
    }
}
