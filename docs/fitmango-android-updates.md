# Aktualizacje FITMango na Androidzie

**FITMango-signed-release-APK** z **FITMango Android CI** jest jedyną paczką przeznaczoną do aktualizacji istniejącej instalacji. **FITMango-debug-APK** to paczka testowa; jej klucz może się różnić między uruchomieniami CI. Nie odinstalowuj obecnej aplikacji, jeśli Android odrzuci instalację.

## Jednorazowe przygotowanie

1. Znajdź oryginalny APK odpowiadający wersji zainstalowanej na telefonie i klucz prywatny, którym został podpisany. Klucz upload do sklepu może się różnić od podpisu aplikacji ze sklepu. Sam publiczny odcisk nie pozwala odzyskać klucza.
2. Lokalnie odczytaj publiczne informacje z oryginalnego APK:
   - `apksigner verify --print-certs stary.apk` → **Signer #1 certificate SHA-256 digest**.
   - `aapt dump badging stary.apk` → **versionCode** w wierszu package.
   - Potwierdź, że plik odpowiada faktycznie zainstalowanej aplikacji (pakiet com.example). Jeżeli nie masz takiego pliku lub klucza, nie zgaduj.
3. W repozytorium **Settings → Secrets and variables → Actions → Variables** ustaw `FITMANGO_SIGNING_CERT_SHA256` i `FITMANGO_INSTALLED_VERSION_CODE` na zweryfikowane wartości. Numer bazowy zachowuj stabilnie; nie zmniejszaj go.
4. W **Secrets** skonfiguruj oryginalny `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS` i `KEY_PASSWORD`. Zachowaj kopię klucza poza repozytorium. Nigdy nie przesyłaj klucza ani haseł przez czat ani nie umieszczaj ich w kodzie.

## Każde wydanie

CI kompiluje i testuje debug, oznaczony jednoznacznie jako testowy, oraz pokazuje jego publiczny odcisk i versionCode. Podpisane wydanie jest możliwe wyłącznie z pełną konfiguracją, po testach i po sprawdzeniu rzeczywistego podpisu, nazwy pakietu i rosnącego versionCode. W przypadku braku konfiguracji push pozostawia tylko debug, a ręczne uruchomienie podpisywania zgłasza błąd. Nieprawidłowy odcisk, wersja lub pakiet blokują publikację podpisanego APK.

Przed pierwszą aktualizacją wykonaj i sprawdź zaszyfrowaną kopię zapasową. Otwórz wyłącznie podpisane APK bez odinstalowywania. Android powinien zaoferować **Aktualizuj**. Po aktualizacji sprawdź dane i historię. CI nie dowodzi, że telefon ma oczekiwany podpis, ani nie zastępuje weryfikacji kopii.
