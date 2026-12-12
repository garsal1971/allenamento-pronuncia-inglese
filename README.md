# Allenamento Pronuncia Inglese

App Android installabile per allenare la pronuncia inglese: l'app pronuncia
una parola o frase semplice di tutti i giorni, tu la ripeti, e l'app ti
ascolta e valuta la pronuncia con punteggio e stelle.

- **Nome app:** Allenamento Pronuncia Inglese
- **Pacchetto:** `com.salvatore.pronunciainglese`
- **Versione:** 1.0 (versionCode 1)
- **minSdk 24** (Android 7.0+) · **targetSdk 34** (Android 14)
- **Firma:** debug (chiave di debug generata da Gradle) — adatta
  all'installazione manuale, non al Play Store.

## Come funziona

L'interfaccia è una pagina web autonoma (`app/src/main/assets/index.html`)
mostrata in una WebView nativa. La WebView di Android non offre una sintesi
vocale funzionante, quindi l'app include un ponte nativo:

- `MainActivity.java` espone `window.AndroidSpeech` con sintesi vocale
  (TextToSpeech, voci en-US ed en-GB, anche lenta) e riconoscimento vocale
  (SpeechRecognizer) nativi di Android.
- `assets/polyfill.js` collega la pagina al ponte nativo emulando le API
  Web Speech (`speechSynthesis`, `SpeechRecognition`) che la pagina usa.

La lista delle parole è dentro l'APK (68 parole e frasi in 4 livelli, con
significato in italiano e consigli di pronuncia), quindi non serve internet
per usarla; il riconoscimento vocale può però usare il servizio vocale di
Google e funziona meglio online.

## Compilazione con GitHub Actions (consigliata)

Il workflow `.github/workflows/build-apk.yml` compila l'APK debug a ogni
push su `main` e a ogni avvio manuale: JDK 17, Android SDK, Gradle 8.7,
`./gradlew :app:assembleDebug`, verifica della firma con `apksigner`, e
pubblicazione dell'APK come artifact `allenamento-pronuncia-inglese-debug`
(tab Actions → run → Artifacts).

Due file binari non stanno nel repository e vengono generati in CI:

- `gradle/wrapper/gradle-wrapper.jar` — generato con `gradle wrapper`.
- le icone `ic_launcher.png` — generate da `icon/icon.svg` con
  `scripts/generate-icons.sh` (richiede `rsvg-convert`).

## Compilazione in locale

Serve JDK 17 e Android SDK (platform 34). Una volta sola, genera wrapper e
icone:

```bash
gradle wrapper --gradle-version 8.7   # se gradle-wrapper.jar manca
bash scripts/generate-icons.sh        # richiede rsvg-convert
./gradlew :app:assembleDebug
# APK: app/build/outputs/apk/debug/app-debug.apk
```

Test del flusso web (pagina + ponte simulato, richiede Node e jsdom):

```bash
node scripts/test-web-flow.js
```

## Installazione sul telefono

1. Scarica l'APK dall'artifact della run Actions (o compila in locale).
2. Copialo sul telefono e toccalo per installarlo; se Android chiede di
   consentire l'installazione da quella sorgente, abilitala nelle
   impostazioni proposte e riprova.
3. Al primo avvio consenti il permesso **Microfono** (serve per "Ripeti tu").
4. Tocca **Ascolta** per sentire la parola, poi **Ripeti tu** e pronunciala:
   l'app mostra punteggio, stelle e cosa ha capito.

## Stato di verifica

- L'APK v1.0 è stato verificato staticamente (firma valida, permessi e
  componenti presenti, flusso web testato con jsdom: 9 controlli superati).
- **Non è ancora stato provato su un telefono vero**: installazione, voce
  di "Ascolta" e riconoscimento di "Ripeti tu" vanno confermati sul campo.
  Se il riconoscimento segnala "service-not-allowed", il telefono potrebbe
  non avere i servizi vocali Google aggiornati.

## Struttura

```
app/
  build.gradle
  src/main/
    AndroidManifest.xml
    java/com/salvatore/pronunciainglese/MainActivity.java
    assets/index.html      # interfaccia + lista parole
    assets/polyfill.js     # ponte verso TTS e riconoscimento nativi
    res/values/{strings,styles}.xml
icon/icon.svg              # sorgente dell'icona (le PNG sono generate)
scripts/generate-icons.sh  # genera le icone launcher dall'SVG
scripts/test-web-flow.js   # test del flusso web con ponte simulato
.github/workflows/build-apk.yml
```
