# Suoni da produrre con Suno

Elenco dei suoni per «L'Indovino con Una!», sito e app Android TV, con i prompt pronti da incollare in Suno. I prompt sono in inglese e descrivono solo il suono, senza nomi di artisti o di canzoni.

**Per cominciare bastano i 7 effetti con priorità 1.** Le musiche di attesa e classifica finale ci sono già, in `OST/`.

## Prima di generare: i diritti

Il progetto è open source, quindi chiunque potrà scaricare i file.

- Secondo il [centro assistenza di Suno](https://help.suno.com/en/articles/2416769), i brani creati **con un abbonamento Pro o Premier attivo** sono di chi li crea e si possono usare anche a scopo commerciale. Quelli del **piano gratuito** restano di Suno e sono solo per uso non commerciale.
- **Abbonarsi dopo non sistema** i brani già creati col piano gratuito: vanno rigenerati.
- Conserva per ogni file il link di Suno e la data di creazione.

## Come usare Suno

Suno ha una modalità [Sounds](https://help.suno.com/en/articles/10625537) (in beta) dentro Create, fatta per questo:

1. Apri **Create** e scegli **Sounds**.
2. Scegli **One Shot** per gli effetti, **Loop** per ciò che si ripete.
3. Imposta **Key: C major** quando la tabella dice «Do». Imposta i BPM solo dove indicati.
4. Incolla il prompt. Ogni volta Suno propone due versioni: genera due o tre volte e tieni la migliore.

**Se il risultato non convince:**

| Problema | Aggiungi o cambia |
|---|---|
| Troppo lungo | `very short, under half a second, abrupt ending` |
| Parte in ritardo | `immediate attack, no intro, no silence at the start`, poi taglia l'inizio |
| Troppo elettronico | `acoustic, real instruments, close-miked` |
| Sembra un pezzo di canzone | `single isolated sound effect, no melody, no beat` |
| Compaiono voci | `no vocals, no voices` |
| Coda troppo lunga | `dry, no reverb` |

Suno non rispetta sempre la durata chiesta: conta su un taglio a mano.

## La regola più importante

**Mentre suona la canzone da indovinare non deve suonare altro.** Un effetto può coprire proprio la nota che fa riconoscere il brano. Gli effetti stanno prima dell'ascolto, dopo la rivelazione e nelle attese. Per questo non sono previsti il ticchettio del tempo e il suono «qualcuno ha risposto».

## Stile comune

**Quiz televisivo italiano del sabato sera, suonato da una piccola band.** Caldo, spiritoso, un po' retrò: non un videogioco e non un'app aziendale.

Perché i suoni sembrino una famiglia, ogni prompt usa gli stessi strumenti (vibrafono, pianoforte, spazzole, fiati con sordina), la stessa tonalità e un suono asciutto. Se scrivi prompt nuovi, chiudili così:

```text
1960s Italian TV quiz show style, small live lounge band, warm, playful, dry, close-miked, no vocals
```

## Priorità 1: gli effetti essenziali

### `entra`: un giocatore entra nella stanza
One Shot · Do · 0,3–0,5 s

```text
Single cheerful vibraphone ding, two quick rising notes, soft mallets, warm and friendly, immediate attack, very short, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `via`: inizia la partita
One Shot · Do · 1–1,5 s. Deve finire secco: subito dopo parte la canzone.

```text
Short snare drum roll into one bright brass section stab, game show start, energetic and playful, abrupt ending with no tail, dry, about one second, small live lounge band, 1960s Italian TV quiz show style, no vocals
```

### `rivela`: compare la risposta esatta
One Shot · Do · 0,8–1,2 s. Si sente a ogni canzone: meglio discreto.

```text
Small elegant ta-da reveal, vibraphone and muted brass playing a short two-chord resolution, satisfying but understated, about one second, dry, 1960s Italian TV quiz show style, no vocals
```

### `giusta`: risposta giusta
One Shot · Do · 0,5–0,8 s

```text
Correct answer chime, three quick ascending vibraphone notes in a major key, bright, happy, clean attack, very short, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `sbagliata`: risposta sbagliata
One Shot · 0,5–0,8 s. Deve far sorridere, non umiliare.

```text
Funny wrong answer sound, muted trombone wah-wah, two short descending notes, comedic and gentle, not harsh, very short, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `tempo-scaduto`: nessuna risposta in tempo
One Shot · 0,6–1 s. Va riconosciuto rispetto a `sbagliata`.

```text
Single small brass gong hit, time is up, neutral and round, soft mallet, short natural decay under one second, dry, isolated sound effect, no melody, no vocals
```

### `vittoria`: si annuncia il vincitore
One Shot · Do · 3–5 s. È il momento più grande; poi parte la musica della classifica finale.

```text
Triumphant winner fanfare, brass section with vibraphone, piano and cymbal swell, joyful rising phrase ending on one big final chord, three to four seconds, clean ending, small live lounge band, 1960s Italian TV quiz show style, no vocals
```

## Priorità 2: danno ritmo

### `prossima`: si passa alla canzone successiva
One Shot · 0,3–0,5 s

```text
Soft short whoosh, like a vinyl record being flipped, light paper texture, smooth, immediate attack, very short, dry, isolated transition sound effect, no melody, no vocals
```

### `classifica`: le righe della classifica si muovono
One Shot · Do · 0,6–1 s

```text
Fast ascending vibraphone glissando, light and sparkling, under one second, soft mallets, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `serie-2`, `serie-3`, `serie-4`: risposte giuste di fila
One Shot · Do · 0,6–0,9 s. Per le tre versioni cambia solo `three` in `four` e poi in `five`.

```text
Winning streak chime, three quick ascending vibraphone notes with a light finger snap and brushed cymbal, excited, bright, under one second, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `suspense`: prima di annunciare il vincitore
One Shot · 2–3 s. Si attacca a `vittoria`.

```text
Snare drum roll building suspense, starts quiet and grows louder, stops suddenly with complete silence, two to three seconds, dry, no cymbal at the end, no melody, no vocals
```

### `allunga`: in presenza, si concede un ascolto più lungo
One Shot · 0,2–0,4 s

```text
Two quick wood block clicks, second one higher, tick-tick, crisp, very short, dry, isolated sound effect, no melody, no vocals
```

### `punto`: in presenza, si assegna il punto
One Shot · 0,4–0,6 s

```text
Single hotel desk bell ding, clear and cheerful, one hit only, short decay, close-miked, dry, isolated sound effect, no melody, no vocals
```

## Priorità 3: rifiniture

### `tocco`: si sceglie una risposta sul telefono
One Shot · 0,05–0,1 s

```text
Single soft finger snap, very short, close-miked, dry, immediate attack, isolated sound effect, no music, no vocals
```

### `esce`: un giocatore esce
One Shot · Do · 0,3–0,4 s

```text
Two quick descending vibraphone notes, soft and quiet, gentle goodbye, very short, dry, isolated sound effect, 1960s Italian TV quiz show style, no vocals
```

### `collegato`: una TV si collega come Schermo
One Shot · Do · 0,5–0,8 s

```text
Short reassuring electric piano and vibraphone chord, device connected, warm, soft attack, under one second, dry, isolated sound effect, no vocals
```

### `errore`: connessione persa
One Shot · 0,4–0,6 s

```text
Two low soft marimba notes, descending, gentle warning, calm and not alarming, very short, dry, isolated sound effect, no vocals
```

### `classica-vinta`: gioco classico, canzone indovinata
One Shot · Do · 1–1,5 s

```text
Short happy victory jingle, vibraphone and muted brass, quick rising phrase with one final chord, about one second, dry, small live lounge band, 1960s Italian TV quiz show style, no vocals
```

### `classica-persa`: gioco classico, tentativi finiti
One Shot · Do · 1–1,5 s

```text
Short comedic losing jingle, muted trombone sliding down, then one soft friendly piano chord, affectionate, about one second, dry, 1960s Italian TV quiz show style, no vocals
```

### `sigla`: apertura dell'app sulla TV
One Shot · Do · 1,5–2 s. È il logo sonoro del gioco.

```text
Sonic logo, four memorable vibraphone notes with finger snaps and upright bass, ends on a warm chord, catchy and simple, two seconds, dry, 1960s Italian TV quiz show style, no vocals
```

Per muoversi nei menu della TV non serve nulla: il box ha già il suo clic.

## Altre musiche di sottofondo

Il gioco sceglie a caso tra i brani disponibili, al 65% del volume delle canzoni. Per aggiungerne altri usa la creazione normale di brani, in modalità **Instrumental**, e punta a 1–2 minuti.

**Attesa**

```text
Instrumental lounge groove, 1960s Italian TV quiz show waiting room, upright bass, brushed drums, vibraphone, finger snaps, light Hammond organ, 104 BPM, C major, relaxed and playful, sparse arrangement with room for conversation, steady energy, no build-up, no vocals
```

**Classifica finale**

```text
Instrumental celebratory big band swing, 1960s Italian TV variety show finale, bright brass, vibraphone, walking bass, lively drums, 128 BPM, C major, joyful and elegant, steady energy suitable for background, no vocals
```

Evita introduzioni lente e finali sfumati: il brano si ripete.

## Come consegnarli

- **Formato:** scarica in **WAV** se il tuo piano lo permette, altrimenti nella qualità più alta. Alla conversione pensiamo noi. I file attuali in `OST/` finiscono in `.m4a` ma contengono audio Opus: prima di usarli sul sito vanno convertiti, per sicurezza su iPhone.
- **Bordi:** taglia il silenzio all'inizio, altrimenti il suono arriva in ritardo. Alla fine lascia spegnere la coda.
- **Volume:** picchi non oltre −3 dBTP, effetti a un livello simile tra loro, con `tocco` ed `entra` un po' più piano e `vittoria` un po' più forte.
- **Nomi:** quelli dei titoli qui sopra, in minuscolo, per esempio `giusta.wav`. Per più versioni: `giusta-1.wav`, `giusta-2.wav`.

### Prova prima di consegnare

1. Ascoltali dalle casse della TV e da un telefono, non solo in cuffia.
2. Ripeti `rivela` e `giusta` quindici volte di fila: se stancano, accorciali o abbassali.
3. Metti `via` e `prossima` subito prima di una canzone: l'inizio deve restare pulito.

## Dove si sentiranno

- **TV o Regia**, cioè il dispositivo da cui esce la musica: tutti i suoni di gruppo.
- **Telefono di chi gioca:** al massimo `tocco`, `giusta` e `sbagliata`, e meglio spenti di serie. Dieci telefoni che suonano insieme in salotto fanno confusione, e c'è già la vibrazione.
