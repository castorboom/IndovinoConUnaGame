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
| **Classica** | `/` | La canzone del giorno: sei tentativi, a ogni errore si sblocca un pezzo di brano in più (1, 2, 4, 8, 16, 30 secondi). |
| **Party – host** | `/party/host` | Si apre su **TV, iPad o computer**: crea la stanza, mostra codice e QR, fa ascoltare le canzoni e mostra la classifica. |
| **Party – giocatore** | `/party/play` | Ognuno entra dal proprio telefono o tablet con il codice (o il QR) e sceglie fra quattro risposte: più sei veloce, più punti fai. |

L'app è una **PWA** installabile (su iPad: Condividi → «Aggiungi alla schermata Home»). La schermata host è pensata
per le TV: testo che scala con lo schermo, navigazione da tastiera/telecomando, schermo sempre acceso (Wake Lock) e
modalità a tutto schermo.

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

- **Catalogo musicale** – `src/lib/catalog.ts` usa l'[iTunes Search API](https://performance-partners.apple.com/search-api),
  pubblica e senza chiavi, che fornisce anteprime da 30 secondi. La canzone del giorno è scelta in modo deterministico
  dalla data, quindi non serve un database condiviso. Per cambiare fornitore basta riscrivere questo file.
- **Party** – Firebase Realtime Database + accesso anonimo. L'host è l'unica autorità: playlist e risposte esatte
  restano sul suo dispositivo; nel database finisce solo ciò che i giocatori possono vedere.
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
