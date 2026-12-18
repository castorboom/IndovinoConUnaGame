# L'Indovino Con Una! - Music Game

![React](https://img.shields.io/badge/react_19-%2320232a.svg?style=for-the-badge&logo=react&logoColor=%2361DAFB)
![Vite](https://img.shields.io/badge/vite-%23646CFF.svg?style=for-the-badge&logo=vite&logoColor=white)
![TypeScript](https://img.shields.io/badge/typescript-%23007ACC.svg?style=for-the-badge&logo=typescript&logoColor=white)
![TailwindCSS](https://img.shields.io/badge/tailwindcss_4-%2338B2AC.svg?style=for-the-badge&logo=tailwind-css&logoColor=white)
![Firebase](https://img.shields.io/badge/firebase-%23039BE5.svg?style=for-the-badge&logo=firebase)
![PWA](https://img.shields.io/badge/PWA-5A0FC8?style=for-the-badge&logo=pwa&logoColor=white)

L'Indovino con Una! è un gioco musicale che mette alla prova la tua conoscenza degli artisti italiani: ascolti un
frammento di una canzone e devi indovinarne titolo e artista il più rapidamente possibile.

*L'Indovino con Una! is a music game about Italian hits: listen to a short snippet and guess the song as fast as you
can — on your own, or in Party mode with a shared TV/iPad screen.*

Il progetto nasce come fork di [Heardle Italia](https://github.com/DavideBri/heardle-ita), a sua volta fork di
[Heardle TR](https://github.com/agtokty/heardle-turkish).

## Modalità di gioco

| | Percorso | Come funziona |
|---|---|---|
| **Classica** | `/` | Partite libere su un brano a caso: sei tentativi, a ogni errore si sblocca un pezzo di brano in più (1, 2, 4, 8, 16, 30 secondi). |
| **Party – Regia** | `/party/host` | Il dispositivo dell'host. Sceglie fra **Online** e **In presenza**, comanda la partita e la proietta. |
| **Party – Giocatore** | `/party/play` | Solo online: ognuno entra dal proprio telefono o tablet con il codice (o il QR). |
| **Party – Schermo** | `/party/screen` | La vista per il pubblico, da mostrare sulla TV: niente comandi e mai la risposta prima della rivelazione. |

### Le due modalità Party

- **Online** – risposta multipla per tutti: i giocatori rispondono dal proprio dispositivo e, se vuole, anche l'host
  (inserendo il proprio nome quando crea la stanza). Più sei veloce, più punti fai.
- **In presenza** – l'host fa il presentatore: fa ascoltare il brano un pezzo alla volta come nel gioco classico
  (1, 2, 4, 8, 16, 30 secondi), vede la risposta esatta, decide chi ha indovinato e tiene i punteggi
  (6 punti al primo ascolto, poi 5, 4, 3, 2, 1). I giocatori non usano dispositivi.

### Proiettare sulla TV (Google Cast, AirPlay, HDMI)

Dalla Regia, il pulsante **Proietta** offre:

- **Google Cast** – «Trasmetti lo Schermo» usa la Presentation API di Chrome per mandare lo Schermo a un Chromecast.
- **Seconda finestra** – apre lo Schermo in un'altra finestra: per un monitor/TV via HDMI, per «Trasmetti scheda» di
  Chrome o per condividere la finestra con AirPlay da Mac.
- **Altro dispositivo** – si apre `/party/screen` e si inserisce il codice: per il browser di una smart TV, oppure per
  l'**iPad/iPhone duplicato con AirPlay** (lo Schermo sull'iPad, la Regia su un altro dispositivo).
- **Audio** – può uscire dalla Regia (predefinito; su Safari si può inviare a un dispositivo AirPlay) oppure dallo
  Schermo proiettato.

In modalità online la Regia mostra già la stessa vista del pubblico, quindi si può anche duplicare direttamente lo
schermo dell'host. In presenza no: la Regia contiene la risposta esatta, va proiettato lo Schermo.

L'app è una **PWA** installabile (su iPad: Condividi → «Aggiungi alla schermata Home»). Schermo e Regia online sono
pensati per le TV: testo che scala con lo schermo, navigazione da tastiera/telecomando, schermo sempre acceso.

## Sviluppo

Serve Node 22+.

```bash
npm install
npm run dev          # server di sviluppo
npm run build        # typecheck + build di produzione in dist/
npm run lint
npm test             # test unitari (Vitest)
npm run test:rules   # test delle regole del database (emulatore Firebase, serve Java 21+)
npm run test:e2e     # test end-to-end Playwright: build reale + emulatori + catalogo simulato
```

La configurazione sta in `.env` (vedi `.env.example`). Sono tutti valori **pubblici**: qualunque variabile `VITE_*`
finisce nel bundle del browser, quindi lì non vanno mai messi segreti.

## Architettura

- **Catalogo musicale** – il catalogo è curato dal backoffice `/admin` (Firestore) e pubblicato in `published/*`;
  il gioco lo legge via REST e lo tiene in cache (`src/lib/published.ts`). Se non c'è un catalogo pubblicato,
  `src/lib/catalog.ts` usa come riserva l'[iTunes Search API](https://performance-partners.apple.com/search-api),
  pubblica e senza chiavi, che fornisce anteprime da 30 secondi.
- **Import nel backoffice** – da CSV, testo incollato o link di una playlist Spotify (`api/spotify.ts`, credenziali solo sul
  server). Le playlist create da Spotify non sono leggibili via API: si incollano i link dei brani. `src/admin/tagHints.ts`
  propone i tag (nome della lista, decennio, artista, genere), da confermare prima di salvare.
- **Party** – la Regia è l'unica autorità: playlist, risposte esatte e punteggi restano sul dispositivo dell'host.
  Online usa Firebase Realtime Database + accesso anonimo; in presenza Firebase serve solo se si collega uno Schermo
  con il codice. La Regia invia allo Schermo un'istantanea di ciò che il pubblico può vedere (`src/party/screenLink.ts`)
  via BroadcastChannel, Presentation API o database.
- **PWA** – `vite-plugin-pwa` (service worker Workbox, aggiornamento automatico).

## Sicurezza

- **Nessun segreto nel client.** La v2 conteneva client id e secret di Spotify nel bundle: sono stati rimossi, ma
  restano nella cronologia git e **vanno revocati** dalla dashboard Spotify.
- **Regole del database** (`database.rules.json`, verificate da `npm run test:rules`): tutto chiuso per default; una
  stanza la modifica solo il suo host; ogni giocatore scrive solo il proprio profilo e una sola risposta per round, con
  l'orario del server; le risposte degli altri le legge solo l'host; ogni campo ha tipo e lunghezza validati.
- **Content-Security-Policy** generata in build (`vite.config.ts`): niente script inline, niente iframe, connessioni
  solo verso gli host necessari. Su Firebase Hosting si aggiungono gli header in `firebase.json`.
- **Dati esterni non fidati**: risposte del catalogo, dati letti dal database e `localStorage` vengono validati prima
  dell'uso (inclusi gli host degli URL di audio e copertine).

### Messa in produzione della modalità Party

1. Nella console Firebase abilita **Authentication → Accesso anonimo**.
2. Pubblica le regole: `npm run deploy:rules` (controlla che `.firebaserc` punti allo stesso progetto di `.env`).
3. Consigliato: limita la chiave API web ai tuoi domini e attiva **App Check** per frenare gli abusi.

## Deploy

- **Firebase Hosting**: `npm run build && npx firebase deploy --only hosting,database`
- **GitHub Pages**: `npm run deploy:pages` (pubblica `dist/`, che include `CNAME` e il fallback `404.html`)
