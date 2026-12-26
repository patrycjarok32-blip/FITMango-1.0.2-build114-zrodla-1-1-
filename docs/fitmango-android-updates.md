# Aktualizacje FITMango na Androidzie

**FITMango-stable-signed-APK** z **FITMango Android CI** to stała, podpisana wersja ("FITMango Stały", pakiet `com.example.fitmango`). Starsza wersja testowa `com.example` pozostaje odrębną aplikacją. Paczka `FITMango-debug-APK` nie jest aktualizacją wersji stałej ani starych losowo podpisanych APK.

## Pierwsza instalacja i bezpieczne przeniesienie

1. W starej aplikacji wykonaj świeżą szyfrowaną kopię do wybranego folderu i zachowaj ją oraz hasło prywatnie.
2. Zainstaluj **FITMango-stable-signed-APK** obok starej aplikacji. Nie usuwaj, nie czyść danych i nie zastępuj starej.
3. W **FITMango Stały** wybierz Profil → Ustawienia → Kopia zapasowa → Przywróć z pliku. Wybierz kopię, wpisz hasło, sprawdź podgląd i potwierdź.
4. Sprawdź posiłki, przepisy, zdjęcia, pomiary, treningi, zapisane serie, plan wideo i klucze AI zawarte w kopii. Połącz ponownie Health Connect w Profilu. Zmiana pakietu oznacza nowe uprawnienia. Przenieś się do nowej aplikacji dopiero po sprawdzeniu danych. Pozostaw starą jako zabezpieczenie; nie odinstalowuj jej, by dokonać aktualizacji.

## Konfiguracja wydawcy (jednorazowa)

Stały, prywatny klucz podpisu musi pozostać niezmieniony. Nie umieszczaj klucza, haseł ani ich kodowania w repozytorium, artefaktach publicznych czy rozmowach. W zabezpieczonych GitHub Actions Secrets ustaw **FITMANGO_STABLE_KEYSTORE_BASE64**, **FITMANGO_STABLE_STORE_PASSWORD**, **FITMANGO_STABLE_KEY_ALIAS**, **FITMANGO_STABLE_KEY_PASSWORD**. Zachowaj prywatną kopię odzyskiwania klucza niezależnie od repozytorium. Nie generuj kolejnego klucza przy każdym wydaniu.

W Actions Variables zapisz publiczny SHA-256 certyfikatu jako **FITMANGO_STABLE_CERT_SHA256** i bazę **FITMANGO_STABLE_VERSION_FLOOR** (10000 dla nowego pakietu). Numer wydania to stała baza plus rosnący numer uruchomienia workflow. Nie zmieniaj bazy w dół i nie publikuj starych, ponownie uruchomionych buildów jako nowych wersji. Klucz dla poprzedniego pakietu nie jest potrzebny do pierwszej równoległej instalacji.

CI weryfikuje rzeczywisty podpis APK, dokładny pakiet, versionCode oraz odróżnia debug od wydania stałego. Brak konfiguracji lub niezgodny certyfikat blokuje publikację stabilnego APK. Nie podpisujemy APK kluczem debug. Zapisywane są wyłącznie publiczny odcisk i numer w podsumowaniu.

Każdą następną wersję instaluj przez **Aktualizuj** (ten sam pakiet i certyfikat, nowszy versionCode), bez odinstalowywania. Jeśli instalator zgłosi konflikt, wybierz Anuluj. Weryfikacja CI nie zastępuje sprawdzenia instalacji i danych na fizycznym telefonie.
