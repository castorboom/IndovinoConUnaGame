# TODO

## Bloccanti (prima di andare online)

- [x] **Pubblicare il lavoro su GitHub.** Il push dal container è rifiutato (account con sola lettura): applicare
      `indovinoconuna-v3.bundle` da un clone locale e fare push del branch `claude/nice-archimedes-ahher5`.
- [ ] **Revocare le credenziali Spotify** (client id/secret): erano nel bundle della v2 e restano nella cronologia git.
- [x] **Allineare il progetto Firebase**: `.firebaserc` punta a `heardleita`, `.env` a `headrdleitalialoris`.
- [ ] **Abilitare l'accesso anonimo** in Firebase Authentication.
- [ ] **Pubblicare le regole del database**: `npm run deploy:rules`.
- [ ] **Provare il catalogo reale** (`npm run dev`): l'iTunes Search API non è mai stata chiamata davvero durante lo
      sviluppo (rete bloccata), nei test è simulata. Verificare canzone del giorno, ricerca e playlist Party.

## Da verificare su dispositivi veri

- [ ] Trasmissione a un **Chromecast** con «Trasmetti lo Schermo» (Presentation API, Chrome).
- [ ] **AirPlay**: duplicazione schermo da iPad/iPhone con lo Schermo aperto, e invio del solo audio da Safari.
- [ ] Autoplay dell'audio su Safari (iPad) e sul browser di una smart TV, sia dalla Regia sia dallo Schermo.
- [ ] Leggibilità e navigazione col telecomando su una TV.
- [ ] Installazione come PWA su iPad e Android.
- [ ] Limite di richieste dell'iTunes API (~20/min per IP) con più persone sulla stessa rete Wi-Fi.

## Sicurezza e produzione

- [ ] Limitare la chiave API web di Firebase ai domini del sito.
- [ ] Attivare **Firebase App Check** (oggi chiunque può creare stanze con l'accesso anonimo).
- [ ] Controllare che la Content-Security-Policy non blocchi tag caricati dal contenitore GTM (es. pubblicità).
- [ ] Decidere l'hosting (Firebase Hosting o GitHub Pages): su Pages gli header di `firebase.json` non si applicano.
- [ ] Verificare i termini d'uso dell'iTunes Search API per questo tipo di utilizzo (anteprime, attribuzione).
- [ ] Pulizia delle stanze abbandonate: oggi vengono solo sovrascritte dopo 12 ore, non cancellate.

## Gioco

- [ ] Artisti omonimi nel catalogo (es. «Alice», «Nada», «Mango», «Tosca», «Ron»): filtrare meglio i risultati.
- [ ] Rivedere e ampliare l'elenco degli artisti (`src/lib/artists.ts`).
- [ ] Party in presenza: squadre, penalità per risposta sbagliata, punteggi per ascolto configurabili.
- [ ] Party online: indicare chi è disconnesso; oggi un giocatore sparito si aspetta fino a fine tempo.
- [ ] Classica: conto alla rovescia per la prossima canzone del giorno.
- [ ] La canzone del giorno dipende dall'ordine dei risultati iTunes: può differire tra utenti. Valutare un elenco
      fisso se serve che sia identica per tutti.

## Qualità

- [ ] Capire il fallimento isolato del test e2e Party (visto una volta, non riprodotto).
- [ ] Verificare che la CI (`.github/workflows/ci.yml`) passi su GitHub: non è mai stata eseguita.
- [ ] `npm audit`: 0 vulnerabilità in produzione, ma restano avvisi nelle dipendenze di sviluppo (firebase-tools).
- [ ] Icona «maskable» per la PWA e immagine social aggiornata con la modalità Party.
