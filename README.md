# msphotodesign.pl – Mobilne Studio Eventowe

Natywna aplikacja na Androida (Kotlin + Jetpack Compose + Material 3) dla mobilnego studia
fotograficznego **msphotodesign.pl** – wesela, eventy i portrety. Cały workflow w jednej aplikacji:

1. **Import z aparatu Canon EOS R6 Mark III** – folder obserwowany, USB-C OTG (PTP) lub Wi-Fi PTP/IP
   (+ tryb Demo z przykładowymi portretami do testów bez aparatu).
2. **Edycja „WHITE STUDIO B&W GLOW”** – wysoki kontrast, high-key (niemal białe tło), głębokie czernie,
   naturalne tony skóry i miękki efekt Glow / Halation. Kadr 10x15 cm (2:3), obrót 90°, podgląd przed/po,
   biała ramka studyjna z podpisem `msphotodesign.pl`.
3. **Wydruk na Canon SELPHY CP1500** – 10x15 cm (4x6"), 300 DPI (1200x1800 px) przez systemowy
   Android Print Framework (Canon Print Service / Mopria, Wi-Fi lub Wi-Fi Direct), kolejka druku,
   auto-wydruk i zapis przetworzonych JPG do folderu wydarzenia.

Układ responsywny (`WindowSizeClass`): **tablet w poziomie – 3 kolumny**
(Kolejka z aparatu | Edycja | Eksport i wydruk), **telefon – dolna nawigacja** (Import / Edycja / Wydruk).
Motyw: ciemne studio (`#121212`, karty `#1E1E1E`, akcenty `#2E7D32` / `#4CAF50`, białe przyciski główne).

## Kolor, presety Lightroom i eksport JPG

- **Edycja w kolorze:** presety `KOLOR NATURALNY`, `KOLOR WEDDING (JASNY)`, `KOLOR KONTRAST` (te same suwaki co B&W,
  plus `Nasycenie` i `Temperatura`; glow działa też w kolorze).
- **Preset Lightroom:** w panelu stylów kliknij **Importuj preset (.xmp / .lrtemplate)** i wskaż jeden lub kilka plików
  (np. wyeksportowanych z Lightroom Classic). Presety są zapamiętywane w aplikacji; suwak `Siła presetu` miesza efekt z oryginałem.
  Obsługiwane ustawienia: Ekspozycja, Kontrast, Światła, Cienie, Biele, Czernie, Nasycenie, Vibrance,
  Temperatura/Odcień (względne), konwersja do B&W i **krzywa tonalna** (ToneCurvePV2012).
  Dodatkowo HSL (8 pasm) i Split Toning. Pomijane: Clarity/Texture/Dehaze, Color Grading 3-way, winieta, ziarno, maski i profile aparatu.
  Presety z Lightroom Mobile (`.dng`) nie są obsługiwane – wyeksportuj preset jako `.xmp`.
  To przybliżenie wyglądu, nie wierna kopia silnika Adobe – kolory mogą się nieco różnić.
- **Wbudowany preset „Nowy Trzcionka”:** barwa wzorowana na dostarczonych zdjęciach referencyjnych (reportaż ślubny):
  ciemna, filmowa ekspozycja, przycięte światła bez czystej bieli, ciepłe cienie i półtony, oliwkowa przyciemniona zieleń,
  bogate ciepłe czerwienie. Parametry dobrano pomiarowo (percentyle luminancji, balans RGB w strefach, odcień zieleni).
  To przybliżenie wyglądu, a nie oficjalny preset autora. Dostępny w sekcji „Presety Lightroom”, z suwakiem siły.
- **Wydruk i eksport:** `DRUKUJ TERAZ` (10x15 cm), `Drukuj + Zapisz na dysku` oraz `Eksportuj do JPG (bez druku)`.
  Eksport zapisuje przetworzony JPG (do 6000 px dłuższego boku, z ramką i podpisem, jeśli włączone)
  w `Pictures/msphotodesign/<nazwa wydarzenia>/`.

## Retusz, edycja zbiorcza i własne presety

- **Retusz portretu (per zdjęcie):** wygładzanie skóry 0–100% (maska barwy skóry, ograniczana do twarzy, jeśli
  `android.media.FaceDetector` je wykryje; filtr dwustronny na zmniejszonej mapie, działa pasami także dla 30 Mpx),
  prostowanie horyzontu -10°..+10° z automatycznym kadrowaniem (bez pustych rogów) oraz siatka „trzecich” w podglądzie
  (tylko nakładka, nie trafia do wydruku ani eksportu). Retusz działa w podglądzie, wydruku i eksporcie JPG.
- **Miniatury ze stylem:** przełącznik w kolejce renderuje miniatury (360 px, w tle, cache LRU) z własnym stylem każdego zdjęcia.
- **Kopiuj / wklej ustawienia, zaznaczanie zbiorcze:** przytrzymaj miniaturę, by zaznaczyć wiele zdjęć; pasek akcji
  (zaznacz wszystkie, zastosuj styl, wklej, anuluj). „Zastosuj do wszystkich” ustawia styl także jako domyślny.
- **Moje presety:** „Zapisz jako preset” zapisuje aktualny styl trwale (`files/user_presets`); „Eksportuj do .xmp” tworzy preset
  Camera Raw / Lightroom (look 1:1; style suwakowe tylko jako przybliżenie – Glow to ujemna Clarity).

## Obsługa eventu: trwałość, oceny, statystyki, kopia, IPP

- **Trwały stan** (`state.json` w filesDir, zapis atomowy z debounce): statusy, oceny, tagi, styl, geometrie, kolejka druku, statystyki.
  Po restarcie zadania QUEUED wracają do kolejki, a DIALOG/SENDING są oznaczone „Przerwano – ponów” (przycisk PONÓW).
- **Ustawienia** (koło zębate w nagłówku): nie wygaszaj ekranu, tryb kiosk (przypięcie ekranu, blokada Wstecz, wyjście przez
  przytrzymanie kłódki + opcjonalny PIN 4 cyfry jako hash z solą), tryb druku, statystyki i kaseta, kopia zapasowa.
- **Oceny i filtry:** 1–5★, odrzucenie, tag; filtry (≥3★, odrzucone, (nie)wydrukowane), sortowanie, zakres godzin, szukanie po nazwie/tagu.
  Odrzucone zdjęcia nie są auto-drukowane.
- **Statystyki i papier:** liczniki wydarzenia, wykres wydruków na godzinę, licznik kasety (domyślnie 108), blokada druku przy 0.
- **Kopia zapasowa:** folder wybrany przez SAF (pendrive OTG), kopia przyrostowa oryginałów i eksportów, opcjonalnie automatyczna.
- **Druk IPP (eksperymentalny):** `print/ipp/` – klient IPP/1.1 na surowym gnieździe HTTP związanym z Wi-Fi, wykrywanie mDNS
  (`_ipp._tcp`), stan drukarki w pigułce, fallback do okna systemowego. Nie był testowany z fizyczną drukarką.

## Lista zdjęć „do pracy”

- W kolejce z aparatu zaznaczasz zdjęcia **kółkiem w prawym górnym rogu miniatury** (pasek nad siatką: *Zaznacz wszystkie* / *Wyczyść*).
  Zaznaczenie jest zapamiętywane. Gdy nic nie jest zaznaczone, pracujesz na wszystkich zdjęciach.
- W edycji przyciski **Poprzednie / Następne** przechodzą po zaznaczonych zdjęciach (pozycja „3 / 8”); to samo kółko zaznacza bieżące zdjęcie.
- W wydruku przycisk **DRUKUJ ZAZNACZONE (N)** wysyła do druku wszystkie zaznaczone (chronologicznie, pomija już wydrukowane).
- Na telefonie podgląd ma ok. 40% wysokości ekranu, a kadr przesuwasz **przytrzymaniem i przeciągnięciem** – zwykłe przeciągnięcie przewija stronę.

## Tryb PROSTY / ZAAWANSOWANY

Przełącznik w nagłówku (zapamiętywany; w trybie kiosk ukryty, żeby gość go nie zmieniał). Tryb tylko ukrywa elementy – niczego nie kasuje.

- **Prosta:** kolejka z aparatu (auto-import, import ręczny, wybór źródła), wybór stylu jednym kliknięciem (bez suwaków),
  obrót, biała ramka, podgląd przed/po, `DRUKUJ TERAZ`, liczba kopii, kolejka druku, licznik odbitek i kasety.
- **Zaawansowana:** dodatkowo suwaki, presety Lightroom i własne, retusz i prostowanie, kopiowanie ustawień i edycja zbiorcza,
  miniatury ze stylem, oceny/tagi/filtry, auto-wydruk, podpis, eksport JPG, ustawienia (kiosk, IPP, statystyki, kopia zapasowa).

## Architektura

| Warstwa | Zawartość |
|---|---|
| `vm/StudioViewModel` | MVVM, `StateFlow`, kolejka druku (Channel), render podglądu live (`collectLatest`) |
| `importer/` | `FolderSource` (SAF, wykrywanie stabilnych plików), `UsbSource` + `WifiPtpSource` (własna implementacja PTP: `Ptp.kt`), `DemoSource` |
| `imaging/BwGlowEngine` | Szarość → Biele → Kontrast (krzywa S) → Cienie → Glow (highlights → rozmycie → Screen), obróbka pasami (działa też dla zdjęć 30+ Mpx) |
| `imaging/ImageIO` | Dekodowanie (`ImageDecoder`), kadr 2:3 z przesunięciem, ramka, podpis, eksport 300 DPI, zapis przez MediaStore |
| `print/PrintController` | `PrintManager` + własny `PrintDocumentAdapter` (4x6", bez marginesów, N kopii) |
| `ui/` | Compose: `StudioApp`, kolumny, komponenty, motyw |

Silnik filtrów to zoptymalizowana obróbka bitmapy w tle (nie AGSL), dzięki czemu ten sam kod
generuje podgląd i plik do druku/zapisu.

## Własne logo

Podmień plik:

```
app/src/main/res/drawable/logo_msphotodesign.png
```

(najlepiej PNG z przezroczystym tłem, białe/jasne logo, wysokość ok. 200–300 px). Dopóki pliku nie ma,
aplikacja pokazuje wektorowy fallback: ikona przysłony + napis „MSPHOTODESIGN.PL”.
Po dodaniu pliku zbuduj aplikację ponownie (lub wypchnij zmianę do `main` i pobierz nowy APK z GitHub Actions).

## Instalacja APK (tablet / telefon)

1. Wejdź w zakładkę **Releases** tego repozytorium i pobierz najnowszy plik `.apk`
   (lub: **Actions → Build APK → artefakt** `msphotodesign-studio-debug-apk`).
2. Otwórz pobrany plik na urządzeniu. Gdy Android zapyta, zezwól przeglądarce / menedżerowi plików
   na **instalowanie nieznanych aplikacji** (Ustawienia → Aplikacje → Specjalny dostęp).
3. Zainstaluj i uruchom „msphotodesign.pl Studio”. Wymagany Android 10+ (API 29).

Budowanie lokalnie: `./gradlew assembleDebug` (JDK 17 + Android SDK 35) → `app/build/outputs/apk/debug/app-debug.apk`.

## Połączenie z aparatem Canon EOS R6 Mark III

Źródło wybierasz w kolumnie importu (**Źródło → ZMIEŃ**) lub klikając pigułkę `APARAT`.

- **Folder obserwowany (zalecane na evencie):** wskaż folder, do którego trafiają zdjęcia – np. folder
  synchronizowany przez *Canon Camera Connect* albo `DCIM` karty w czytniku USB-C. Nowe pliki JPG/RAW są
  pobierane automatycznie, gdy zakończy się ich zapis. Gdy obok RAW leży JPG o tej samej nazwie, importowany jest JPG.
- **USB-C OTG:** w aparacie ustaw tryb połączenia USB na import zdjęć / PTP (nie „zdalne sterowanie”
  innego programu), połącz kablem USB-C i zaakceptuj zgodę na dostęp do urządzenia.
- **Wi-Fi PTP/IP (eksperymentalny):** połącz tablet z siecią Wi-Fi aparatu / routera, w ustawieniach źródła
  wpisz adres IP aparatu (port 15740). Zgodność zależy od trybu Wi-Fi aparatu – Canon nie zawsze
  udostępnia standardowy PTP/IP; w razie problemów użyj folderu obserwowanego.
- **Demo:** symulator generuje przykładowe portrety (i nowe zdjęcie co ok. 15 s) – do testów całego workflow.

**Uwaga o RAW:** system Android zwykle nie dekoduje CR3. Aplikacja używa wtedy osadzonej miniatury EXIF
(o ile jest dostępna). Na evencie zalecane jest fotografowanie w **RAW+JPEG** albo samego JPEG.

## Połączenie z drukarką Canon SELPHY CP1500

1. Podłącz SELPHY do Wi-Fi (lub użyj Wi-Fi Direct) wg instrukcji drukarki.
2. Na tablecie włącz usługę druku: **Ustawienia → Drukowanie → Canon Print Service** (lub *Mopria Print Service*)
   i upewnij się, że drukarka jest widoczna.
3. W aplikacji kliknij **DRUKUJ TERAZ (10x15 cm)** – otworzy się systemowe okno wydruku z ustawionym
   formatem 4x6" (10x15 cm), 300 dpi, bez marginesów. Kliknięcie pigułki `DRUKARKA` otwiera ustawienia druku Androida.

Ograniczenia, o których warto wiedzieć: Android nie pozwala zwykłej aplikacji drukować „po cichu” – każde zadanie
(także z **Auto-wydruku**) przechodzi przez systemowe okno wydruku, a zadania są wysyłane po kolei. Status
pigułki `DRUKARKA` wynika ze stanu zadań druku (system nie udostępnia poziomu papieru/tuszu).
Zapis „Drukuj + Zapisz na dysku” trafia do `Pictures/msphotodesign/<nazwa wydarzenia>/` (pełna rozdzielczość, do 6000 px dłuższego boku).

## CI/CD

Workflow `.github/workflows/build-apk.yml` przy każdym `push` do `main` (oraz ręcznie – `workflow_dispatch`)
buduje `app-debug.apk` (JDK 17), publikuje go jako artefakt i tworzy wydanie w **GitHub Releases**.
