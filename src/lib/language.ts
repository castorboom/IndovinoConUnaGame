import { baseTitle, normalize, primaryArtist } from './text';

/** Lingua del titolo, per proporre alternative che non si scartino a colpo d'occhio. */
export type Language = 'it' | 'other';

/** Ciò che serve per decidere: i tag ci sono solo nel catalogo pubblicato. */
interface Song {
  title: string;
  artist: string;
  tags?: string[];
}

const words = (list: string) => new Set(list.split(' '));

/** Parole comuni solo in italiano (senza accenti, come le lascia `normalize`). */
const ITALIAN = words(
  'a in no su le o all dell dall nell sull quell quel quegli bel il lo gli i un uno una di del dello della dei degli delle al allo alla ai agli alle dal dalla dai nel nella nei nelle sul sulla sui col ' +
    'e ed che chi cui non piu ma perche quando quanto quanti come dove mai sempre ancora senza con per tra fra se sei sono siamo siete e era ero eri ' +
    'ho hai ha abbiamo avete hanno avevo sara saro sarai vorrei voglio vuoi vuole posso puoi puo devo devi fare fai faccio fa dire dimmi dammi vieni vado vai va andare ' +
    'mi ti ci vi si me te noi voi io tu lui lei loro mio mia miei mie tuo tua tuoi tue suo sua nostro nostra questo questa quello quella quelli ' +
    'amore cuore vita notte giorno giorni sole mare cielo luna stella stelle mondo donna donne uomo uomini ragazzo ragazza ragazzi bambino bambina ' +
    'anima occhi mano mani bacio baci acqua fuoco vento estate inverno primavera citta strada casa canzone canzoni musica parole sogno sogni tempo ' +
    'bella bello bellissima grande piccolo piccola nuovo nuova ultimo ultima primo prima solo sola insieme tutto tutta tutti tutte niente nulla qualcosa ' +
    'ciao buongiorno addio grazie oggi domani ieri adesso ora allora poi gia qui qua cosi bene male meglio troppo tanto poco molto anche fino due tre cento mille anni ' +
    'balla ballo ballare canta cantare amare amo ami ama amarti vivere morire volare sognare correre parlami ricordi ricordati',
);

/** Parole comuni in inglese, spagnolo, francese e tedesco, ma non in italiano. */
const OTHER = words(
  'the a an of and or to in on at for from with without into is are was were be been am not no do does did dont cant wont aint its im ive youre ill ' +
    'i you he she it we they my your his her our their me him us them this that these those what who why how when where all every some any more ' +
    'love baby heart life night day days sun sea sky moon star stars world woman women man men boy boys girl girls child soul eyes hand kiss fire water wind summer winter ' +
    'city street home house song music words dream dreams time beautiful little big new last first only alone together everything nothing something ' +
    'hello goodbye thank please today tomorrow yesterday now then here there up down out over under back away never always forever again still just like ' +
    'one two three hundred thousand dance dancing sing singing want wanna gonna need know feel live die fly run go get got let make take give tell say come stay ' +
    'black white blue red rock roll party king queen good bad crazy young old high sweet ' +
    'el los las y con mi tu su que por para muy mas yo corazon vida noche dia mundo mujer te quiero amor sin esta este soy eres ' +
    'le les des du et je ne pas une dans pour avec sur qui moi toi mon ma ta jour nuit monde amour ' +
    'der die das und ich du nicht ist mit',
);

/** In entrambi gli elenchi («in», «a», «no», «me»…): da sole non dicono nulla. */
const BOTH = new Set([...ITALIAN].filter((w) => OTHER.has(w)));

const ITALIAN_TAGS = /^(italiani|cantautori|sanremo)$|cantautori italiani/;
const OTHER_TAGS = /^internazionale$/;

/** Positivo = italiano, negativo = straniero, 0 = non si capisce. */
function titleScore(title: string): number {
  // «(From "Robin Hood")» e «(feat. …)» non fanno parte del titolo.
  const list = normalize(baseTitle(title)).split(' ').filter(Boolean);
  let score = 0;
  for (const word of list) {
    if (BOTH.has(word)) continue;
    if (ITALIAN.has(word)) score += 2;
    else if (OTHER.has(word)) score -= 2;
  }
  if (score) return score;
  // Nessuna parola nota: quasi tutte le parole italiane finiscono per vocale e non usano queste lettere.
  for (const word of list) {
    if (word.length < 3 || /^\d+$/.test(word)) continue;
    if (/[jkwxy]|th|sh|oo|ee|ck|ght/.test(word) || /[^aeiou]$/.test(word)) score -= 1;
    else if (/(zione|mente|ezza|ita|are|ere|ire|ato|ata|ati|ando|endo|etto|etta|ino|ina|gli|cchi|glia)/.test(word)) score += 1;
  }
  return score;
}

function tagScore(tags: readonly string[] | undefined): number {
  let score = 0;
  for (const tag of tags ?? []) {
    if (ITALIAN_TAGS.test(tag)) score = Math.max(score, 1);
    else if (OTHER_TAGS.test(tag)) return -1;
  }
  return score;
}

/**
 * Riconosce la lingua di ogni titolo di una raccolta. Conta prima il titolo, che è ciò che si legge: un brano
 * inglese di un artista italiano va con gli stranieri. Se non basta, i tag e poi gli altri brani dell'artista.
 */
export function languageOf(songs: readonly Song[]): (song: Song) => Language {
  const known = new Map<Song, Language>();
  const artists = new Map<string, number>();
  const artistOf = (song: Song) => normalize(primaryArtist(song.artist));
  for (const song of songs) {
    const vote = Math.sign(titleScore(song.title)) + 2 * tagScore(song.tags);
    const key = artistOf(song);
    artists.set(key, (artists.get(key) ?? 0) + vote);
  }
  const decide = (song: Song): Language => {
    const title = titleScore(song.title);
    // Una parola nota decide; un indizio debole cede ai tag e all'artista.
    const score = Math.abs(title) >= 2 ? title : tagScore(song.tags) || artists.get(artistOf(song)) || title;
    return score < 0 ? 'other' : 'it';
  };
  return (song) => {
    const language = known.get(song) ?? decide(song);
    known.set(song, language);
    return language;
  };
}
