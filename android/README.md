# L'Indovino con Una! per Android e Google TV

App nativa (Kotlin e Jetpack Compose), un solo modulo `:app`, da Android 6 in su. Usa le stesse stanze del sito: TV, telefoni e browser giocano insieme.

Su **Google TV e i box Android TV** esiste solo il Party, tutto col telecomando:

- **Schermo**: la vista per il pubblico, collegata col codice della stanza.
- **Ospita una partita**: la Regia, online o in presenza.

Su **telefoni e tablet**, in verticale e in orizzontale, ci sono anche:

- **Partecipa**: si entra in una stanza e si risponde. Dopo una chiusura o un riavvio si riprende la partita lasciata a metà.
- **Gioca da solo**: il gioco classico, con le stesse regole e statistiche del sito. Sulla TV non c'è.

Chi non ha l'app entra dal sito, inquadrando il QR.

## Entrare in fretta in una partita

- **Partite qui vicino.** Durante la sala d'attesa la Regia online (TV, telefono o tablet) annuncia la stanza sulla rete locale con mDNS, servizio `_indovino._tcp`, nome «CODICE dispositivo». I telefoni e i tablet sulla stessa rete la mostrano nella Home e in «Partecipa»: un tocco sceglie la stanza, uno entra. Una stanza che sul server non c'è più non viene mostrata. Le reti per ospiti, che isolano i dispositivi, non danno errori: l'elenco resta vuoto.
- **Inquadra il QR**, in «Partecipa». Usa lo scanner di Google Play Services, quindi l'app non chiede il permesso della fotocamera; senza Play Services il tasto non compare. Accetta solo i QR del sito o un codice di stanza. Al primo uso lo scanner può doversi scaricare.
- **Codice** di quattro caratteri, sempre possibile.

## Preparazione

- JDK 21 in `JAVA_HOME`.
- Android SDK: crea `local.properties` con `sdk.dir=C\:/Users/<utente>/AppData/Local/Android/Sdk`. La piattaforma 37 e i build-tools 36 si scaricano da soli se la licenza dell'SDK è già accettata.
- Il file `.env` del sito, nella cartella sopra, per le build che parlano col Firebase vero.

## Comandi

```bash
tools/gw.sh :app:assembleDebug                    # con gli emulatori Firebase del PC
tools/gw.sh :app:assembleProva                    # col Firebase vero e ottimizzata, per provarla sulla TV
tools/gw.sh :app:assembleDebug -Pfirebase=prod    # col Firebase vero, ma lenta: solo per cercare errori
tools/gw.sh :app:testDebugUnitTest :app:lintDebug # test e controlli, senza dispositivo
tools/gw.sh :app:assembleRelease                  # ridotta con R8, non firmata
```

Gli APK finiscono in `app/build/outputs/apk`. `tools/gw.sh` fa girare una sola build alla volta: se viene interrotto può restare la cartella `.gradle-agent-lock`, da togliere a mano dopo aver controllato che nessun Gradle sia in corso.

Per Google Play: `tools/gw.sh :app:bundleRelease`, che lascia il pacchetto in `app/build/outputs/bundle/release`. La firma si legge da `keystore.properties` (fuori da git) con `storeFile`, `storePassword`, `keyAlias` e `keyPassword`; senza, il pacchetto non è firmato. A ogni caricamento va aumentato `versionCode`.

## Con quale Firebase parla

| Build | Firebase | Indirizzo nei QR |
|---|---|---|
| debug | Emulatori su `10.0.2.2` (auth 9099, database 9000). Altro host: `-PemulatorHost=…` | `http://<host degli emulatori>:5173`, o `-PpublicUrl=…` |
| debug con `-Pfirebase=prod` | Quello vero, senza statistiche | `VITE_PUBLIC_URL` |
| prova | Quello vero, senza statistiche | `VITE_PUBLIC_URL` |
| release | Quello vero, con le statistiche | `VITE_PUBLIC_URL` |

Dal file `.env` si leggono solo cinque valori pubblici; `.env.local` non viene mai letto. Con gli emulatori il catalogo pubblicato non c'è: la musica arriva da iTunes e la scelta degli album non compare.

## Installarla su un box Android TV via Wi-Fi

PC e TV devono essere sulla stessa rete. `adb` è in `%LOCALAPPDATA%\Android\Sdk\platform-tools`.

1. Sulla TV: Impostazioni > Dispositivo > Informazioni, premi più volte su «Build» finché compaiono le Opzioni sviluppatore (i nomi cambiano da una marca all'altra).
2. Collegati:
   - **Android 13 o successivo.** Attiva «Debug wireless», scegli l'accoppiamento con codice e usa la porta mostrata lì; per `connect` serve l'altra porta, quella della pagina principale del debug wireless.

     ```bash
     adb pair IP:PORTA_ACCOPPIAMENTO
     adb connect IP:PORTA
     ```
   - **Versioni precedenti.** Attiva «Debug USB», collega la TV col cavo una volta e poi staccalo. Su alcuni box la porta 5555 è già aperta e basta `adb connect`.

     ```bash
     adb tcpip 5555
     adb connect IP:5555
     ```
3. Installa e controlla che l'app compaia nella schermata iniziale, col suo banner:

   ```bash
   tools/gw.sh :app:assembleProva
   adb -s IP:PORTA install -r app/build/outputs/apk/prova/app-prova.apk
   ```

La prestazione si giudica solo con `prova`: sul TIMVISION Box si avvia in 1,1 secondi, la debug in circa 4.

Debug e prova mostrano in basso un pannello con CPU, memoria, disegno e audio, scritto anche nel log (`adb logcat -s IcuDebug`). CH+, MENU o un tasto colorato segnano il momento in cui si nota un difetto.

Finite le prove, spegni il debug sulla TV.

### Le schermate del palco senza rete

```bash
adb shell am start -S -n it.indovinoconuna.app/.debug.GalleryActivity --es phase question --es motion lite --ei players 30
```

`phase`: `lobby`, `lobby-offline`, `question`, `question-offline`, `reveal`, `reveal-offline`, `final`. `motion`: `full`, `lite`, `reduced`. Destra e sinistra cambiano pagina, OK ripete le animazioni.

## Provare con gli emulatori del PC

Dalla cartella del sito avvia gli emulatori Firebase (gli stessi dei test: progetto `demo-indovino`, auth e database). Con un dispositivo vero:

```bash
adb reverse tcp:9000 tcp:9000
adb reverse tcp:9099 tcp:9099
tools/gw.sh :app:assembleDebug -PemulatorHost=127.0.0.1
```

Perché un telefono senza app possa entrare dal QR serve anche il sito avviato in locale con gli stessi emulatori, e il suo indirizzo in `-PpublicUrl=`.

## Test

I test girano sulla JVM e non toccano la rete. `app/src/testDebug` contiene dispositivi finti (Robolectric):

- una TV 1920×1080: `TvRemoteTest` gioca col solo telecomando, `TvShotsTest` disegna le pagine;
- telefoni da 360×640 e 360×740 (anche coi caratteri ingranditi e in orizzontale) e tablet da 800×1280, con barre di sistema e tastiera finte: `TouchFlowTest`, `PlayerTouchTest`, `ClassicTouchTest` e `JoinTest` li usano col dito e cercano testi tagliati e comandi troppo piccoli, `TouchShotsTest` disegna le altre pagine.

Per salvare le pagine e guardarle:

```bash
tools/gw.sh :app:testDebugUnitTest --tests "*TvShotsTest" -Pshots=C:/una/cartella
tools/gw.sh :app:testDebugUnitTest --tests "*.touch.*" --tests "*PlayerTouchTest" -Pshots=C:/una/cartella
```

Accanto a ogni immagine c'è un file di testo con l'elemento a fuoco e i testi tagliati o fuori schermo. La prima volta Robolectric scarica Android da Maven Central. Queste prove non dicono nulla su fluidità, audio, telecomandi, fotocamera e rete locale veri.

## Che cosa manca

- **Prove su telefoni e tablet veri**: partite vicine fra dispositivi diversi, scansione del QR, vibrazione, tastiera, rotazione, audio, TalkBack. Finora solo test sulla JVM.
- **Link diretti**: l'app dichiara `/party/play` e `/party/screen`, ma da Android 12 i link si aprono nel browser finché sul sito non c'è `.well-known/assetlinks.json` col pacchetto `it.indovinoconuna.app` e lo SHA-256 del certificato di firma (quello di Play App Signing, se si pubblica su Play). Sulla TV un link `/party/play` porta alla Home.
- **targetSdk 37**: servirà il permesso `ACCESS_LOCAL_NETWORK`, da chiedere durante l'uso, per le partite vicine.
- **Pubblicazione**: testi, immagini e risposte per la Play Console sono in [`store/`](store/scheda-google-play.md), con ciò che manca prima della produzione.
- **Firebase**: l'app è registrata e usa la propria chiave (`ANDROID_FIREBASE_*` nel `.env`). Resta da limitarla al pacchetto e allo SHA-1 della firma in Google Cloud.
- **Prove su un box vero**: animazioni, audio, tastiera, margini dello schermo.

## Risorse di terzi

- Atkinson Hyperlegible Next e Unbounded (`res/font`): SIL Open Font License 1.1.
- Avatar da Noto Emoji (`res/drawable-nodpi/avatar_*.png`): SIL Open Font License 1.1.
- I testi delle licenze sono in `res/raw` e nella pagina «Licenze» dell'app.
