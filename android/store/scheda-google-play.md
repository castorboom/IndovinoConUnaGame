# Scheda di Google Play

Testi da incollare nella Play Console. Le immagini sono in `immagini/`.

## Scheda principale

| Campo | Valore |
|---|---|
| Nome (max 30) | L'Indovino con Una! |
| Categoria | Gioco › Musica |
| Email di contatto | scrivialoris@gmail.com |
| Sito | https://indovinoconuna.it |
| Privacy | https://indovinoconuna.it/privacy |
| Prezzo, pubblicità, acquisti | Gratis, nessuna pubblicità, nessun acquisto |

**Descrizione breve (max 80)**

> Ascolta, riconosci la canzone, rispondi per primo. Da soli o in gruppo sulla TV.

**Descrizione completa**

> L'Indovino con Una! è il gioco musicale da fare in salotto: parte una canzone, quattro titoli, trenta secondi. Chi la riconosce per primo fa più punti.
>
> IN GRUPPO
> • Apri la partita sulla TV, sul tablet o sul telefono: ognuno risponde dal proprio dispositivo.
> • Sei sulla stessa rete Wi-Fi? La partita compare da sola: un tocco e sei dentro. Altrimenti inquadra il QR o scrivi il codice di quattro caratteri.
> • Chi non ha l'app gioca dal browser.
> • Da 5 a 50 canzoni, scegliendo gli anni e i generi che preferisci.
> • Autoplay: la canzone successiva parte da sola.
>
> IN PRESENZA
> Un presentatore fa ascoltare il brano un pezzo alla volta e assegna i punti. Ai giocatori non serve il telefono.
>
> DA SOLI
> Sei ascolti sempre più lunghi per trovare il titolo, con le tue statistiche.
>
> SU ANDROID TV
> Si comanda tutto col telecomando: la TV mostra domande, punteggi e classifica finale.
>
> Gratis, senza pubblicità e senza registrazione. Il codice è open source.

## Immagini

| Uso | File |
|---|---|
| Icona | `icona-512.png` |
| Grafica in evidenza | `grafica-in-evidenza-1024x500.jpg` |
| Telefono | `telefono-1…6.jpg` |
| Tablet 7" e 10" | `tablet-1…4.jpg` |
| Android TV | `tv-1…4.jpg` |
| Banner Android TV | `banner-tv-1280x720.jpg` |

Non mostrano copertine di album.

## Sicurezza dei dati

- L'app raccoglie o condivide dati degli utenti? **Sì, raccoglie.** Condivide? **No.**
- Dati cifrati in transito? **Sì.**
- L'utente può chiedere la cancellazione? **Sì**, via email (vedi la pagina privacy).
- Creazione di un account? **No**: solo un identificativo anonimo, senza accesso.

| Tipo | Raccolto | Obbligatorio | Scopo |
|---|---|---|---|
| Informazioni personali › Nome (il soprannome scelto) | Sì | No, solo per giocare online | Funzionalità dell'app |
| Informazioni personali › ID utente (casuale) | Sì | No, solo per giocare online | Funzionalità dell'app |
| Attività nelle app › Interazioni (risposte e punteggi) | Sì | No, solo per giocare online | Funzionalità dell'app |

I contatori per canzone non sono legati a una persona o a un dispositivo. Anche le librerie di Google (Firebase, scanner QR) dichiarano i propri dati: prima di inviare confrontare con
<https://firebase.google.com/docs/android/play-data-disclosure> e <https://developers.google.com/ml-kit/android-data-disclosure>.

## Contenuti dell'app

- Accesso: tutto disponibile senza credenziali. Nota per chi revisiona: «Per provare il gioco online apri Ospita una partita › Online, scrivi un nome in "Giochi anche tu?" e premi Crea la stanza. Non serve un secondo dispositivo.»
- Annunci: no. App governativa, finanziaria, sanitaria, di notizie: no.
- Pubblico di destinazione: 13 anni e oltre, non rivolta ai bambini.
- Classificazione: gioco; gli utenti vedono i soprannomi degli altri nella stanza; niente chat, posizione o acquisti.

## Prima della produzione

- Le [condizioni di Apple](https://performance-partners.apple.com/search-api) sulle anteprime audio escludono l'uso «for entertainment purposes»: serve un permesso di Apple o una fonte con licenza.
- Test chiuso con almeno 12 persone iscritte per 14 giorni di fila.
- Dopo il primo caricamento: SHA-256 della firma di Google Play in `.well-known/assetlinks.json` e SHA-1 nella chiave Firebase Android.
