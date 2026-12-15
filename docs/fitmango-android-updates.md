# Aktualizacje FITMango na Androidzie

Do aktualizacji używamy tylko paczki **FITMango-signed-release-APK** z **FITMango Android CI**. Paczka **FITMango-debug-APK** jest przeznaczona do testów, nie do aktualizowania podpisanej aplikacji.

1. Użyj klucza i aliasu, który podpisał obecną aplikację. Klucz do przesyłania plików do sklepu może różnić się od podpisu aplikacji zainstalowanej ze sklepu. W **Settings → Secrets and variables → Actions → Secrets** ustaw `KEYSTORE_BASE64`, `STORE_PASSWORD`, `KEY_ALIAS` i `KEY_PASSWORD`. Przechowuj kopię klucza bezpiecznie poza repozytorium. Nie publikuj klucza ani haseł w kodzie lub rozmowie.
2. Opcjonalnie sprawdź publiczny odcisk starego APK poleceniem `apksigner verify --print-certs stary.apk` i zapisz wartość `Signer #1 certificate SHA-256 digest` w **Variables → FITMANGO_SIGNING_CERT_SHA256**. Z ustawioną zmienną CI nie udostępni paczki podpisanej innym kluczem.
3. Po przejściu testów CI tworzy podpisane APK z rosnącym numerem wersji na gałęzi `fresh-mango-ui-build125`, jeśli podpis jest skonfigurowany. Bez sekretów zwykłe uruchomienie pozostawia tylko debug i pokazuje przyczynę w podsumowaniu; ręczna próba podpisania zgłasza brak konfiguracji.
4. Na telefonie otwórz właściwe APK bez odinstalowywania. Sprawdź, czy Android oferuje przycisk **Aktualizuj** i czy po instalacji zachowały się dane. Jeśli Android odrzuci podpis albo nie masz klucza obecnej instalacji, nie odinstalowuj jej bez sprawdzonej kopii zapasowej.
