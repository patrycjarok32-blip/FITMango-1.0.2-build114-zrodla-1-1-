package com.example.sleep

import android.speech.tts.Voice

internal data class MangoNarrationSegment(val text: String, val pauseAfterMillis: Long = 3_000L)
internal enum class MangoNarrationCategory(val label: String) {
    GUIDED("Prowadzone wyciszenie"), STORY("Opowieści na dobranoc"),
    VISUALIZATION("Wizualizacje"), MIND("Spokojne myśli")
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
    )),
    SHOULDERS("Lekkość barków i karku", MangoNarrationCategory.GUIDED, "Spokojna uwaga na barki, kark i dłonie, bez wymuszania ruchu.", listOf(
        MangoNarrationSegment("Znajdź pozycję, w której głowa ma podparcie. Nie trzeba obracać karku ani wykonywać ćwiczeń. Jeśli wygodniej jest zostać bez ruchu, pozostań tak.", 5000),
        MangoNarrationSegment("Zauważ, jak leżą twoje ramiona. Możesz pozwolić łokciom opaść nieco ciężej. Dłonie nie muszą niczego trzymać ani przyciskać.", 8000),
        MangoNarrationSegment("Przenieś uwagę na barki. Nie próbuj ich mocno opuszczać. Po prostu sprawdź, czy możesz odpuścić odrobinę wysiłku.", 10000),
        MangoNarrationSegment("Zauważ okolice szyi i szczęki. Jeśli czujesz napięcie, nie walcz z nim. Wybierz takie ułożenie, które daje ci najwięcej wygody.", 9000),
        MangoNarrationSegment("Pozwól oddechowi płynąć zwyczajnie. Przez chwilę możesz zauważyć spokojny kontakt całych pleców z podłożem.", 10000),
        MangoNarrationSegment("Na dziś wystarczy. Nie trzeba uzyskać żadnego szczególnego odczucia. Pozostań wygodnie albo zakończ sesję, kiedy chcesz.", 6000)
    )),
    LEGS_REST("Odpoczynek dla nóg", MangoNarrationCategory.GUIDED, "Wyciszenie po dniu na nogach lub po sesji siłowej.", listOf(
        MangoNarrationSegment("Zadbaj o wygodne ułożenie nóg. Możesz oprzeć je na podłożu lub na poduszce, jeśli lubisz. Nie musisz niczego rozciągać.", 5000),
        MangoNarrationSegment("Zauważ miejsce, w którym pięty stykają się z materiałem. Przenieś uwagę na palce stóp i pozwól im spoczywać swobodnie.", 8000),
        MangoNarrationSegment("Teraz skieruj uwagę na łydki. Nie oceniaj, czy są bardziej lub mniej zmęczone. Nie potrzebujesz dzisiaj dodatkowych powtórzeń.", 10000),
        MangoNarrationSegment("Pozwól udom oprzeć się na powierzchni. Jeżeli jakieś ułożenie jest nieprzyjemne, zmień je spokojnie, bez pośpiechu.", 9000),
        MangoNarrationSegment("Zauważ, że podłoże przejmuje ciężar twoich nóg. Przez chwilę nie musisz robić niczego więcej.", 10000),
        MangoNarrationSegment("Zostaw dzisiejszą aktywność za sobą. Odpoczynek może zacząć się od zwyczajnego, wygodnego leżenia.", 6000)
    )),
    BOOKSHOP("Księgarnia po zmroku", MangoNarrationCategory.STORY, "Wieczorna księgarnia, ciepłe lampy i zapach papieru.", listOf(
        MangoNarrationSegment("Na małej ulicy stała księgarnia z niebieskimi drzwiami. Po zamknięciu nikt się już nie spieszył. Lampki nad półkami oświetlały równe szeregi książek, a za oknem chodnik powoli cichł.", 5000),
        MangoNarrationSegment("W głębi sklepu, obok regału z atlasami, był fotel w kolorze miodu. Na jego poręczy leżał miękki szal. W małym wazonie stała gałązka eukaliptusa.", 8000),
        MangoNarrationSegment("Kiedy właścicielka porządkowała stolik, przełożyła jedną zakładkę do książki o wyspach. Nie otworzyła jej na nowo. Wiedziała, że opowieść będzie tam również jutro.", 10000),
        MangoNarrationSegment("Z ulicy dochodził sporadyczny szelest liści. Światło odbijało się od szyby, tworząc na podłodze łagodne prostokąty. Na drewnianych półkach nic się nie poruszało.", 9000),
        MangoNarrationSegment("Właścicielka zgasiła lampę przy kasie, a potem tę nad atlasami. Jedno małe światło pozostawiła przy drzwiach, tak żeby księgarnia mogła odpocząć w półmroku.", 10000),
        MangoNarrationSegment("Za niebieskimi drzwiami czekały wszystkie historie, spokojne i bezpieczne. Żadna nie wymagała dokończenia tego wieczoru.", 6000)
    )),
    TRAIN("Nocny pociąg przez dolinę", MangoNarrationCategory.STORY, "Powolna podróż, migające światła i miękkie miejsce przy oknie.", listOf(
        MangoNarrationSegment("Pociąg ruszył z małej stacji, gdy nad doliną zapadał wieczór. W przedziale pachniało świeżym drewnem i herbatą. Przy oknie leżał złożony pled, a światło lampki było przyjemnie ciepłe.", 5000),
        MangoNarrationSegment("Za szybą przesuwały się niskie drzewa i spokojne pola. Co jakiś czas w oddali pojawiało się żółte światło domu. Nie trzeba było liczyć mijanych miejsc ani sprawdzać, która jest godzina.", 8000),
        MangoNarrationSegment("Na stoliku stał zamknięty termos. Obok leżała mapa z zaznaczoną długą linią torów. Można było ją odłożyć, bo pociąg znał swoją drogę.", 10000),
        MangoNarrationSegment("Powoli minęliśmy mały most nad rzeką. Woda odbijała niebo, a po drugiej stronie zaczynała się łąka. Rytm podróży nie zmieniał się i nie domagał uwagi.", 9000),
        MangoNarrationSegment("Za kolejnym zakrętem widać było już tylko ciemne zarysy wzgórz. W przedziale zrobiło się cicho. Na pledzie pojawiła się wąska smuga światła z okna.", 10000),
        MangoNarrationSegment("Nocny pociąg jechał dalej swoim spokojnym tempem. Pasażerowie mogli odpoczywać, a kolejne krajobrazy nie potrzebowały od nich niczego.", 6000)
    )),
    CERAMIC("Mała pracownia ceramiki", MangoNarrationCategory.STORY, "Cicha pracownia i przedmioty w kolorach ziemi.", listOf(
        MangoNarrationSegment("Na skraju miasteczka była pracownia z szerokim oknem. Wieczorem na jej półkach stały miseczki, kubki i małe naczynia w kolorze piasku. Wszystkie czekały, aż ktoś przyjdzie następnego dnia.", 5000),
        MangoNarrationSegment("Na stole pozostał kawałek wilgotnej gliny. Leżał obok drewnianej szpatułki i miski z wodą. Dzień pracy dobiegł końca i nie było potrzeby formować ostatniego naczynia.", 8000),
        MangoNarrationSegment("Na szybie odbijały się ciepłe lampy. Jedna z miseczek miała nieco nierówny brzeg. Właśnie to sprawiało, że przyjemnie wyglądała w dłoniach.", 10000),
        MangoNarrationSegment("Za oknem widać było ogródek z kilkoma kamiennymi stopniami. Na każdym stopniu osiadła odrobina wilgoci. Wieczór spokojnie przesuwał się w stronę nocy.", 9000),
        MangoNarrationSegment("Właściciel poprzestawiał kubki tylko tyle, by zrobić miejsce na jutro. Potem odłożył narzędzia i przetarł stół. Pracownia nie potrzebowała więcej jego wysiłku.", 10000),
        MangoNarrationSegment("Gdy zgasło główne światło, na półce pozostał ciepły blask małej lampy. Glina mogła czekać do rana.", 6000)
    )),
    BEACH_VISTA("Spacer po plaży", MangoNarrationCategory.VISUALIZATION, "Wyobrażony brzeg morza i powolne fale.", listOf(
        MangoNarrationSegment("Jeśli chcesz, wyobraź sobie szeroką spokojną plażę. Możesz też po prostu posłuchać opisu, bez tworzenia wyraźnego obrazu.", 5000),
        MangoNarrationSegment("Pod stopami leży miękki, jasny piasek. W oddali fale dochodzą do brzegu i znikają. Nie musisz do nich podchodzić ani dostosowywać do nich oddechu.", 8000),
        MangoNarrationSegment("Obok ścieżki leżą gładkie kamienie, a nad linią wody pojawia się delikatny blask. Każdy szczegół może pozostać dokładnie taki, jaki sobie wyobrazisz.", 10000),
        MangoNarrationSegment("Możesz wybrać wygodne miejsce, z którego widać horyzont. Nie musisz iść dalej. Zauważ, jak szeroki i spokojny jest krajobraz.", 9000),
        MangoNarrationSegment("Przez chwilę pozwól obrazowi stać się mniej wyraźnym. Jeśli pojawią się myśli, możesz wrócić do odczucia podparcia ciała.", 10000),
        MangoNarrationSegment("Zostaw plażę na brzegu swojej wyobraźni. Wystarczy, że odpoczniesz tam, gdzie jesteś.", 6000)
    )),
    FOREST_VISTA("Łagodna leśna ścieżka", MangoNarrationCategory.VISUALIZATION, "Wyobrażony las, miękki mech i wieczorne światło.", listOf(
        MangoNarrationSegment("Wyobraź sobie, jeśli masz ochotę, cichą ścieżkę w lesie. Powietrze jest łagodne, a między drzewami widać spokojne wieczorne światło.", 5000),
        MangoNarrationSegment("Na brzegu ścieżki rośnie miękki mech. Barwy są nasycone, ale nie jaskrawe. Nie trzeba dostrzegać każdego liścia ani każdego drzewa.", 8000),
        MangoNarrationSegment("Dalej znajduje się polana, na której można się zatrzymać. Zauważ w wyobraźni wygodę miejsca, bez potrzeby przemieszczania się.", 10000),
        MangoNarrationSegment("Możesz pozwolić, by głos był jedynie delikatnym tłem. Jeśli nie widzisz żadnego obrazu, po prostu zostań w wygodnej pozycji.", 9000),
        MangoNarrationSegment("W oddali światło powoli gaśnie. Las nie wymaga planów na jutro, nie oczekuje od ciebie żadnej odpowiedzi.", 10000),
        MangoNarrationSegment("Pozwól tej scenie zniknąć w swoim tempie. Wróć do cichego otoczenia i podparcia ciała.", 6000)
    )),
    CLOUD_VISTA("Chmury nad łąką", MangoNarrationCategory.VISUALIZATION, "Krajobraz szerokiego nieba i powolnego ruchu.", listOf(
        MangoNarrationSegment("Możesz wyobrazić sobie niewielką łąkę i rozległe niebo. Podłoże jest przyjemne, a nad nim powoli przesuwają się jasne chmury.", 5000),
        MangoNarrationSegment("Nie musisz śledzić każdej chmury. Jeśli jedna zniknie z pola widzenia, nie potrzeba szukać następnej. Obraz może być cichy i prosty.", 8000),
        MangoNarrationSegment("Zauważ kilka spokojnych kolorów. Zieleń trawy, przygaszony błękit i delikatny odcień wieczornego światła. Wybierz te, które są dla ciebie przyjemne.", 10000),
        MangoNarrationSegment("Możesz siedzieć w wyobrażonym miejscu tak długo, jak chcesz. Nie ma tutaj niczego do zaliczenia ani do zapisania.", 9000),
        MangoNarrationSegment("Zostaw chmurom ich własne tempo. Jeśli twoje myśli również gdzieś powędrują, mogą na chwilę po prostu się pojawić.", 10000),
        MangoNarrationSegment("Kiedy chcesz, pozwól krajobrazowi wyblaknąć. Zauważ łóżko lub fotel, na którym teraz odpoczywasz.", 6000)
    )),
    WINTER_VISTA("Ciepłe okno zimą", MangoNarrationCategory.VISUALIZATION, "Przytulny obraz ciepłego pokoju i śniegu za szybą.", listOf(
        MangoNarrationSegment("Pomyśl o wygodnym pokoju, w którym świeci mała, ciepła lampka. Za oknem spokojnie pada drobny śnieg.", 5000),
        MangoNarrationSegment("Możesz wyobrazić sobie miękki pled na fotelu. Nie musisz wstawać, żeby go poprawiać. Wszystko, czego potrzebuje ten obraz, już w nim jest.", 8000),
        MangoNarrationSegment("Za szybą powoli przybywa jasnego śniegu. Każdy płatek spada swoim tempem, a światło latarni oświetla małą część chodnika.", 10000),
        MangoNarrationSegment("W pokoju jest spokojnie. Nie trzeba odtwarzać dokładnych szczegółów. Możesz pozwolić, żeby barwy i kształty stały się delikatne.", 9000),
        MangoNarrationSegment("Pozostaw na chwilę obraz ciepłego okna. Zauważ również swoje rzeczywiste podparcie i temperaturę otoczenia.", 10000),
        MangoNarrationSegment("Gdy masz ochotę, zamknij ten wyobrażony widok i odpocznij w ciszy.", 6000)
    )),
    THOUGHTS("Odłóż myśli na jutro", MangoNarrationCategory.MIND, "Łagodne odkładanie zadań bez rozwiązywania ich w łóżku.", listOf(
        MangoNarrationSegment("Jesteś już po dniu, który mógł być pełen różnych spraw. Nie musisz teraz oceniać, jak dobrze sobie z nimi poradziłaś.", 5000),
        MangoNarrationSegment("Jeśli pojawi się myśl o czymś do zrobienia, możesz nazwać ją krótko: sprawa na jutro. Nie trzeba rozwiązywać jej w tej chwili.", 8000),
        MangoNarrationSegment("Wyobraź sobie półkę albo szufladę, w której można pozostawić ten temat. Nie znaczy to, że go ignorujesz. Po prostu wybierasz inną porę.", 10000),
        MangoNarrationSegment("Zauważ teraz coś zwyczajnego w otoczeniu: kontakt dłoni z materiałem, cichy dźwięk lub temperaturę powietrza.", 9000),
        MangoNarrationSegment("Jeśli myśl wróci, nie musisz jej odpychać. Możesz ponownie odłożyć ją na bok i pozwolić uwadze wrócić do wygody.", 10000),
        MangoNarrationSegment("Nie musisz zasnąć na polecenie. Na ten moment wystarczy spokojna chwila bez rozwiązywania zadań.", 6000)
    )),
    KINDNESS("Dobry wieczór dla siebie", MangoNarrationCategory.MIND, "Spokojne przypomnienie, że odpoczynek nie wymaga zasłużenia.", listOf(
        MangoNarrationSegment("Zauważ, że dzisiejszy dzień właśnie się kończy. Niezależnie od tego, ile rzeczy udało się zrobić, możesz teraz dać sobie chwilę przerwy.", 5000),
        MangoNarrationSegment("Nie musisz porównywać swojego dnia z żadnym planem. Możesz odłożyć wszystkie liczby, listy i cele do jutra.", 8000),
        MangoNarrationSegment("Jeśli czujesz napięcie, potraktuj je jak zwyczajne odczucie, nie jak zadanie wymagające natychmiastowej poprawy.", 10000),
        MangoNarrationSegment("Możesz powiedzieć sobie w myślach: zrobiłam tyle, ile mogłam dzisiaj. Jeśli te słowa ci nie odpowiadają, wybierz inne lub pozostań w ciszy.", 9000),
        MangoNarrationSegment("Zauważ kontakt stóp, pleców albo dłoni z podłożem. Pozwól sobie przez chwilę nie spieszyć się nigdzie.", 10000),
        MangoNarrationSegment("Na koniec nie oczekuj od siebie konkretnego wyniku. Odpoczynek ma prawo być prosty i niedoskonały.", 6000)
    )),
    SOUND_FOCUS("Cicha uwaga na dźwięki", MangoNarrationCategory.MIND, "Krótka praktyka skupienia na naturalnych dźwiękach otoczenia.", listOf(
        MangoNarrationSegment("Znajdź wygodne miejsce i wybierz, czy wolisz mieć oczy otwarte, czy zamknięte. Nie musisz szukać idealnej ciszy.", 5000),
        MangoNarrationSegment("Zauważ jeden dźwięk w swoim otoczeniu. Może być bardzo cichy albo wyraźniejszy. Nie trzeba rozpoznawać jego źródła.", 8000),
        MangoNarrationSegment("Pozwól temu dźwiękowi odejść, jeśli wygaśnie. Następny może pojawić się sam. Jeśli jest cisza, możesz po prostu ją zauważyć.", 10000),
        MangoNarrationSegment("Kiedy uwaga odpływa do innych spraw, nie ma w tym niczego niewłaściwego. Możesz spokojnie wrócić do dźwięków albo do podparcia ciała.", 9000),
        MangoNarrationSegment("Nie musisz wychwytywać wszystkiego. Przez chwilę pozwól, żeby otoczenie było tylko delikatnym tłem.", 10000),
        MangoNarrationSegment("Zakończ w wybranym przez siebie momencie. Możesz zostać w tej samej pozycji i odpoczywać.", 6000)
    )),
    NIGHT_RETURN("Powrót do ciszy w nocy", MangoNarrationCategory.MIND, "Krótka narracja po nocnym przebudzeniu, bez presji zaśnięcia.", listOf(
        MangoNarrationSegment("Jeśli obudziłaś się w nocy, nie musisz od razu sprawdzać godziny ani oceniać, ile snu zostało. Możesz najpierw zauważyć wygodę swojego miejsca.", 5000),
        MangoNarrationSegment("Oprzyj uwagę na prostym odczuciu: na miękkim materiale, kontakcie dłoni z kołdrą lub spokojnym dźwięku w otoczeniu.", 8000),
        MangoNarrationSegment("Jeśli pojawiają się myśli, możesz pozwolić im zostać w tle. Nie musisz udowadniać sobie, że umiesz natychmiast ponownie zasnąć.", 10000),
        MangoNarrationSegment("Pozwól oddechowi płynąć zupełnie zwyczajnie. Jeżeli skupianie się na nim nie odpowiada ci, zostań przy odczuciu podparcia.", 9000),
        MangoNarrationSegment("Nie ma tutaj liczenia ani zadania do wykonania. Każda chwila spokojnego odpoczynku może być po prostu chwilą dla ciebie.", 10000),
        MangoNarrationSegment("Możesz zakończyć nagranie i odłożyć telefon, kiedy zechcesz.", 6000)
    )),
    UNFINISHED("Zamknij spokojnie dzień", MangoNarrationCategory.MIND, "Chwila oderwania od listy spraw i niewykonanych zadań.", listOf(
        MangoNarrationSegment("Wyobraź sobie kartkę z dzisiejszą datą. Nie musisz na niej nic zapisywać. Jest po prostu miejscem, w którym kończy się ten dzień.", 5000),
        MangoNarrationSegment("Być może są rzeczy, które cieszą, i takie, które pozostały niedokończone. Niczego nie musisz teraz porządkować ani naprawiać.", 8000),
        MangoNarrationSegment("Możesz wyobrazić sobie, że odkładasz kartkę obok zamkniętego notesu. Jutro będzie możliwość otworzenia nowej strony.", 10000),
        MangoNarrationSegment("Zauważ swoje ręce. Nie muszą przewijać ekranu, szukać informacji ani dopisywać kolejnych punktów.", 9000),
        MangoNarrationSegment("Przenieś uwagę na okolicę barków i pleców, jeśli to dla ciebie naturalne. Nie zmieniaj niczego na siłę.", 10000),
        MangoNarrationSegment("Pozwól dniowi pozostać takim, jaki był. Noc nie jest egzaminem. Możesz po prostu odpocząć.", 6000)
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
