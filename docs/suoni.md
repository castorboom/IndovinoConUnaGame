# Suoni da produrre

Elenco dei suoni per «L'Indovino con Una!», sito e app Android TV. Nessuno è ancora nel gioco: questo è il brief per produrli.

**Per cominciare bastano gli 8 suoni con priorità 1.** Gli altri si aggiungono dopo.

## La regola più importante

**Mentre suona la canzone da indovinare non deve suonare altro.** Un effetto può coprire proprio la nota che fa riconoscere il brano, e nell'ascolto da 1 secondo lo rovina del tutto. Gli effetti stanno quindi prima dell'ascolto, dopo la rivelazione e nelle attese. Per questo non sono previsti il ticchettio del tempo e il suono «qualcuno ha risposto».

## Stile

**Quiz televisivo italiano del sabato sera, suonato da una piccola band.** Caldo, spiritoso, un po' retrò. Non un videogioco e non un'app aziendale.

| Sì | No |
|---|---|
| Strumenti veri o credibili: vibrafono, pianoforte, basso, spazzole, schiocchi di dita, fiati corti | Bip elettronici, suoni a 8 bit, synth aggressivi |
| Attacco netto e coda breve | Riverberi lunghi, rumore di fondo |
| Ironia gentile quando si sbaglia | Sirene, buzzer violenti, risate registrate |
| Un motivo ricorrente di 3 o 4 note | Melodie che ricordano canzoni esistenti |

- **Motivo del gioco.** Inventa 3 o 4 note riconoscibili, come una firma. Tornano nella musica d'attesa, nella rivelazione e nella vittoria: è quello che fa sembrare i suoni una famiglia sola.
- **Tonalità.** Resta su una sola, per esempio Do maggiore, con poche note per suono: ogni effetto può capitare vicino a una canzone in qualunque tonalità.
- **Timbri.** Si ascolta da casse TV e da telefoni: niente che viva solo nei bassi sotto i 150 Hz, e niente acuti taglienti.

## Priorità 1: i suoni essenziali

| File | Quando | Durata | Come deve essere |
|---|---|---|---|
| `attesa` | Sala d'attesa, mentre entrano i giocatori | 60–120 s, in loop | Groove leggero con basso, spazzole e vibrafono, 95–110 bpm. Solo strumentale, con spazio per parlarci sopra. Contiene il motivo |
| `entra` | Un giocatore entra nella stanza | 0,3–0,5 s | «Plin» allegro di vibrafono. Se ne entrano dieci di fila non deve stancare |
| `via` | Inizia la partita | 1–1,5 s | Rullata breve e colpo di fiati: «si comincia!». Finisce secco, perché subito dopo parte la canzone |
| `rivela` | Compare la risposta esatta | 0,8–1,2 s | «Ta-dà» piccolo, con il motivo. Si sente a ogni canzone: soddisfacente ma discreto |
| `giusta` | La risposta era giusta | 0,5–0,8 s | Due o tre note che salgono, luminose |
| `sbagliata` | La risposta era sbagliata | 0,5–0,8 s | Due note che scendono, buffe: un «uo-uo» di trombone con sordina. Deve far sorridere, non umiliare |
| `tempo-scaduto` | Nessuna risposta in tempo | 0,6–1 s | Un gong piccolo o un campanello da hotel. Neutro, diverso da `sbagliata` |
| `vittoria` | Classifica finale, si annuncia il vincitore | 3–5 s | Il momento più grande: fanfara con il motivo completo e un finale netto |

## Priorità 2: danno ritmo

| File | Quando | Durata | Come deve essere |
|---|---|---|---|
| `prossima` | Si passa alla canzone successiva | 0,3–0,5 s | Un fruscio morbido, come una pagina o un disco che gira. Finisce prima che parta la canzone |
| `classifica` | Le righe della classifica si muovono | 0,6–1 s | Scivolata veloce di vibrafono verso l'alto |
| `serie` | Serie di risposte giuste di fila | 0,6–0,9 s | Come `giusta`, ma più ricca. Meglio tre versioni che salgono: `serie-2`, `serie-3`, `serie-4` |
| `suspense` | Prima di annunciare il vincitore | 2–3 s | Rullo di tamburo che cresce e si ferma di colpo, per attaccarsi a `vittoria` |
| `allunga` | In presenza: si concede un ascolto più lungo | 0,2–0,4 s | Un «tic-tic» di legno che sale. Finisce prima dell'ascolto |
| `punto` | In presenza: si assegna il punto a qualcuno | 0,4–0,6 s | Campanella da bancone, una sola |

## Priorità 3: rifiniture

| File | Quando | Durata | Come deve essere |
|---|---|---|---|
| `tocco` | Si sceglie una risposta sul telefono | 0,05–0,1 s | Uno schiocco di dita morbido. Accompagna la vibrazione |
| `esce` | Un giocatore esce o viene rimosso | 0,3–0,4 s | `entra` al contrario: due note che scendono, più piano |
| `collegato` | Una TV si collega come Schermo | 0,5–0,8 s | Accordo breve, rassicurante |
| `errore` | Connessione persa | 0,4–0,6 s | Due note basse e morbide: attira l'attenzione senza allarmare |
| `classica-vinta` | Gioco classico: canzone indovinata | 1–1,5 s | Parente di `vittoria`, in piccolo |
| `classica-persa` | Gioco classico: tentativi finiti | 1–1,5 s | Parente di `sbagliata`, con un finale affettuoso |
| `sigla` | Apertura dell'app sulla TV | 1,5–2 s | Il motivo, da solo. È il logo sonoro del gioco |

Per muoversi nei menu della TV non serve nulla: il box ha già il suo clic.

## Dove si sentiranno

- **TV o Regia**, cioè il dispositivo da cui esce la musica: tutti i suoni di gruppo.
- **Telefono di chi gioca:** al massimo `tocco`, `giusta` e `sbagliata`, e meglio spenti di serie. Dieci telefoni che suonano insieme in salotto fanno confusione, e c'è già la vibrazione.
- Ci sarà un comando per spegnere musica d'attesa ed effetti.

## Come consegnarli

- **Formato:** WAV, 48 kHz, 24 bit. La conversione in M4A (AAC) per il gioco la facciamo noi. Meglio non partire da un MP3.
- **Canali:** stereo per `attesa`, `vittoria` e `sigla`. Per gli altri basta il mono.
- **Bordi:** nessun silenzio all'inizio, altrimenti il suono arriva in ritardo. Alla fine lascia spegnere la coda.
- **Volume:** picchi non oltre −3 dBTP.
  - `attesa` intorno a −23 LUFS: deve restare sotto le voci.
  - Effetti a un livello simile tra loro, con `tocco` ed `entra` un po' più piano e `vittoria` un po' più forte.
- **Loop di `attesa`:** deve ripartire senza stacco, quindi niente dissolvenza finale. Conviene tagliarla a un numero intero di battute.
- **Nomi:** quelli della colonna «File», in minuscolo, per esempio `giusta.wav`. Per più versioni: `giusta-1.wav`, `giusta-2.wav`.

### Prova prima di consegnare

1. Ascoltali dalle casse della TV e da un telefono, non solo in cuffia.
2. Ripeti `rivela` e `giusta` quindici volte di fila: se stancano, accorciali o abbassali.
3. Metti `via` e `prossima` subito prima di una canzone: l'inizio deve restare pulito.

## Diritti

Il progetto è open source, quindi i file saranno scaricabili da chiunque. Vanno bene:

- suoni creati da te, anche con strumenti virtuali la cui licenza consente di distribuire il risultato;
- materiale **CC0**, oppure **CC BY** indicando autore e link.

Non vanno bene le licenze «royalty free» che vietano di ridistribuire il file, le CC con clausola NC o ND, e i campioni presi da canzoni o programmi TV. Se usi un generatore con IA, controlla che il piano che usi conceda uso e ridistribuzione.

Per ogni suono non tuo annota **nome, autore, link e licenza**: finiranno nella pagina delle licenze.
