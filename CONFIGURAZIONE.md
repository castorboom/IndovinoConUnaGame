# Riepilogo della configurazione

Stato della configurazione del progetto al commit che introduce questo file. Nessun valore qui è segreto: sono
identificativi pubblici, che finiscono comunque nel bundle del browser.

## Requisiti

| Cosa | Versione |
|---|---|
| Node | 22 o superiore |
| Java | 21 o superiore, solo per gli emulatori Firebase (`test:rules`, `test:e2e`) |
| Gestore pacchetti | npm (`package-lock.json`) |

## Stack

| Area | Tecnologia |
|---|---|
| Build | Vite 8 |
| UI | React 19, TypeScript 6 (strict), Tailwind CSS 4 |
| PWA | vite-plugin-pwa (service worker Workbox, aggiornamento automatico) |
| Tempo reale | Firebase 13: Realtime Database + accesso anonimo |
| Catalogo musicale | iTunes Search API (pubblica, senza chiavi) |
| Qualità | ESLint 10, Vitest, Playwright, GitHub Actions |

## Variabili d'ambiente (`.env`)

| Variabile | Valore attuale | A cosa serve |
|---|---|---|
| `VITE_PUBLIC_URL` | `https://indovinoconuna.it` | URL canonico e meta tag social |
| `VITE_FIREBASE_API_KEY` | chiave web del progetto | Party online e Schermo via codice |
| `VITE_FIREBASE_AUTH_DOMAIN` | `headrdleitalialoris.firebaseapp.com` | Accesso anonimo |
| `VITE_FIREBASE_DATABASE_URL` | `https://headrdleitalialoris-default-rtdb.europe-west1.firebasedatabase.app` | Realtime Database |
| `VITE_FIREBASE_PROJECT_ID` | `headrdleitalialoris` | Progetto Firebase |
| `VITE_FIREBASE_APP_ID` | id dell'app web | Progetto Firebase |
| `VITE_GTM_ID` | `GTM-W9DXQ3W` | Google Tag Manager (solo build di produzione) |
| `VITE_COOKIEYES_ID` | id del banner | Consenso cookie (solo build di produzione) |
| `VITE_FIREBASE_EMULATOR` | non impostata | Solo nei test: punta l'app agli emulatori locali |

Senza le variabili `VITE_FIREBASE_*` restano disponibili il gioco classico e il Party in presenza (con lo Schermo nella
stessa finestra/browser); non funzionano il Party online e lo Schermo collegato con il codice.

## Firebase

| Voce | Stato |
|---|---|
| Progetto usato dall'app (`.env`) | `headrdleitalialoris` |
| Progetto predefinito della CLI (`.firebaserc`) | `headrdleitalialoris` (allineato) |
| Regole del database | `database.rules.json` (non ancora pubblicate) |
| Accesso anonimo | da abilitare nella console |
| App Check | non attivo |
| Emulatori | Auth su `9099`, Database su `9000`, progetto demo `demo-indovino` |

Statistiche anonime in `stats/tracks/{idBrano}`: solo contatori (`cp`/`cw`/`c0`…`c5` classica, `pp`/`pg` Party) che le regole
consentono di incrementare di 1; le legge solo l'amministratore dal backoffice.

Struttura del database (`rooms/{codice}`): `meta`, `state`, `players`, `scores`, `answers`, `screen`. Il codice stanza
è di 4 caratteri fra `A-Z` e `2-9`, esclusi `I`, `O`, `0`, `1`.

## Hosting

| Voce | Valore |
|---|---|
| Cartella pubblicata | `dist/` |
| Dominio | `indovinoconuna.it` (`public/CNAME`) |
| Firebase Hosting | rewrite di tutte le rotte su `index.html`, header di sicurezza in `firebase.json` |
| GitHub Pages | `npm run deploy:pages`; fallback SPA tramite `404.html`; gli header di `firebase.json` non si applicano |

## Sicurezza

- **Content-Security-Policy**: generata in build da `vite.config.ts` e inserita come `<meta>`. Consente script solo da
  `self`, Google Tag Manager e CookieYes; audio da `*.itunes.apple.com` e `*.mzstatic.com`; connessioni verso iTunes,
  Firebase e gli host di analytics; nessun iframe.
- **Header** (solo Firebase Hosting): `X-Content-Type-Options`, `X-Frame-Options: DENY`, `Referrer-Policy`,
  `Strict-Transport-Security`, `Cross-Origin-Opener-Policy`, `Permissions-Policy`.
- **Regole del database**: chiuso per default; ogni stanza è modificabile solo dal suo host; i giocatori scrivono solo
  il proprio profilo e una risposta per round.

## Rotte

| Percorso | Vista |
|---|---|
| `/` | Gioco classico |
| `/party` | Scelta: ospita, partecipa, schermo |
| `/party/host` | Regia (online o in presenza) |
| `/party/play`, `/party/play/{codice}` | Giocatore (solo online) |
| `/party/screen`, `/party/screen/{codice}` | Schermo per il pubblico |

## Dati salvati nel browser (`localStorage`)

| Chiave | Contenuto |
|---|---|
| `icu:game:v3` | Partita classica in corso |
| `icu:recent:v1` | Ultimi brani ascoltati, da non riproporre subito |
| `icu:published:v1` | Catalogo pubblicato dal backoffice, in cache |
| `icu:stats:v3` | Statistiche (importate dalla vecchia chiave `Game`) |
| `icu:catalog:v1:{artista}` | Cache dei brani per artista, valida 7 giorni |
| `icu:host:v1` | Partita online in corso sulla Regia |
| `icu:presenter:v1` | Partita in presenza in corso sulla Regia |
| `icu:player:v1` | Stanza, nome e avatar del giocatore |
| `icu:screen-audio` | Preferenza «audio dallo Schermo» |
| `played` | Tutorial già visto |

## Parametri di gioco

| Parametro | Valore | Dove |
|---|---|---|
| Passi di ascolto | 1, 2, 4, 8, 16, 30 secondi | `src/classic/game.ts`, `src/party/logic.ts` |
| Tentativi (classica) | 6 | `src/classic/game.ts` |
| Durata round online | 30 secondi | `ROUND_MS` in `src/party/logic.ts` |
| Punti online | da 1000 a 100 in base al tempo, +50 per risposta consecutiva (max +200) | `points()` |
| Punti in presenza | 6, 5, 4, 3, 2, 1 secondo il passo di ascolto | `STEP_POINTS` |
| Canzoni per partita | 5, 10 o 15 | `ROUND_CHOICES` |
| Giocatori in presenza | massimo 12 | `MAX_OFFLINE_PLAYERS` |
| Artisti | 70 | `src/lib/artists.ts` |

## Comandi

| Comando | Cosa fa |
|---|---|
| `npm run dev` | Server di sviluppo |
| `npm run build` | Typecheck e build di produzione in `dist/` |
| `npm run lint` / `npm run typecheck` | Controlli statici |
| `npm test` | Test unitari |
| `npm run test:rules` | Test delle regole del database sull'emulatore |
| `npm run test:e2e` | Test end-to-end sulla build, con emulatori e catalogo simulato |
| `npm run deploy:rules` | Pubblica le regole del database |
| `npm run deploy:pages` | Build e pubblicazione su GitHub Pages |

## CI

`.github/workflows/ci.yml`, su push a `main` e sulle pull request: lint, typecheck, test unitari, test delle regole,
test end-to-end, `npm audit` sulle dipendenze di produzione. Non è ancora mai stata eseguita su GitHub.
