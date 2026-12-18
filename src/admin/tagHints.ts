import { normalize } from '../lib/text';
import type { PlanAction } from './importCsv';
import type { AdminArtist } from './store';

/**
 * Ricognizione dei tag: propone etichette per i brani di un import, da
 * confermare nell'anteprima. Non scrive nulla da sola.
 */
export type HintSource = 'list' | 'decade' | 'artist' | 'genre';

export interface TagHint {
  tag: string;
  source: HintSource;
}

export const SOURCE_LABELS: Record<HintSource, string> = {
  list: 'dal nome della lista',
  decade: 'dall’anno di uscita',
  artist: 'già usati per l’artista',
  genre: 'genere iTunes',
};

const DECADE_TAG = /^anni \d{2,4}$/;

/** 1984 → "anni 80", 2013 → "anni 2010". */
export function decadeTag(year: number | undefined): string | null {
  if (!year || year < 1900) return null;
  const decade = Math.floor(year / 10) * 10;
  return `anni ${decade < 2000 ? decade - 1900 : decade}`;
}

/** Il decennio dichiarato dal nome ("Il meglio degli anni '80", "90s"), se è uno solo. */
export function decadeFromName(name: string): string | null {
  const text = normalize(name);
  const found = new Set<string>();
  for (const m of text.matchAll(/\banni ((?:19|20)?\d0)\b|\b((?:19|20)?\d0)s\b/g)) {
    const n = Number(m[1] ?? m[2]);
    const tag = decadeTag(n >= 1900 ? n : n >= 30 ? 1900 + n : 2000 + n);
    if (tag) found.add(tag);
  }
  return found.size === 1 ? ([...found][0] ?? null) : null;
}

/** Temi ricorrenti nei nomi delle playlist. */
const THEMES: [RegExp, string][] = [
  [/\bsanremo\b/, 'sanremo'],
  [/\b(estate|estat[ei]v[aeio]|summer|tormenton[ei])\b/, 'estate'],
  [/\b(natale|natalizi[aeo]?|christmas)\b/, 'natale'],
  [/\b(amore|love|romantic(?:a|he|o)?)\b/, 'amore'],
  [/\b(cantautor(?:e|i|ato|ale))\b/, 'cantautori'],
  [/\brock\b/, 'rock'],
  [/\b(rap|trap|hip hop)\b/, 'rap'],
  [/\b(indie|itpop)\b/, 'indie'],
  [/\b(dance|disco)\b/, 'dance'],
  [/\b(sigle|cartoni)\b/, 'sigle'],
  [/\beurovision\b/, 'eurovision'],
  [/\bfestivalbar\b/, 'festivalbar'],
];

/** Tag validi per tutta la lista: temi riconosciuti e tag del catalogo citati nel nome. */
export function listHints(name: string, knownTags: Iterable<string>): string[] {
  const text = ` ${normalize(name)} `;
  const out = new Set<string>();
  for (const [pattern, tag] of THEMES) if (pattern.test(text)) out.add(tag);
  for (const tag of knownTags) {
    const wanted = normalize(tag);
    if (wanted.length >= 3 && !DECADE_TAG.test(tag) && text.includes(` ${wanted} `)) out.add(tag);
  }
  return [...out];
}

const GENRES: Record<string, string | null> = {
  'hip hop rap': 'rap',
  'hip hop': 'rap',
  'singer songwriter': 'cantautori',
  'r e b soul': 'soul',
  alternative: 'alternative',
  electronic: 'elettronica',
  soundtrack: 'colonne sonore',
  holiday: 'natale',
  christmas: 'natale',
  'children s music': 'bambini',
  // Troppo generici per scegliere la musica di una partita.
  world: null,
  worldwide: null,
  music: null,
};

export function genreTag(genre: string | undefined): string | null {
  const key = normalize(genre ?? '');
  if (!key) return null;
  return key in GENRES ? (GENRES[key] ?? null) : key;
}

/** Tag presenti su almeno 3 brani e sul 60% di quelli etichettati dell'artista (decenni esclusi). */
export function artistHints(artist: AdminArtist | undefined): string[] {
  const tagged = (artist?.tracks ?? []).filter((t) => t.status !== 'rejected' && t.tags.length);
  const counts = new Map<string, number>();
  for (const t of tagged) for (const tag of new Set(t.tags)) counts.set(tag, (counts.get(tag) ?? 0) + 1);
  return [...counts].filter(([tag, n]) => n >= 3 && n >= tagged.length * 0.6 && !DECADE_TAG.test(tag)).map(([tag]) => tag);
}

/**
 * Le proposte per ogni riga del piano, senza i tag che il brano ha già.
 * I brani che la modalità INSERT lascia come sono non ricevono proposte.
 */
export function planHints(plan: PlanAction[], artists: AdminArtist[], listName: string): TagHint[][] {
  const byId = new Map(artists.map((a) => [a.id, a]));
  const forList = listHints(listName, new Set(artists.flatMap((a) => a.tracks.flatMap((t) => t.tags))));
  const listDecade = decadeFromName(listName);
  return plan.map((action) => {
    if (action.kind !== 'insert' && action.kind !== 'update') return [];
    const track = action.kind === 'insert' ? action.track : action.after;
    const seen = new Set(track.tags);
    const out: TagHint[] = [];
    const add = (tag: string | null, source: HintSource) => {
      if (!tag || seen.has(tag)) return;
      seen.add(tag);
      out.push({ tag, source });
    };
    for (const tag of forList) add(tag, 'list');
    if (listDecade) add(listDecade, 'list');
    else add(decadeTag(track.year), 'decade');
    for (const tag of artistHints(byId.get(action.artistId))) add(tag, 'artist');
    if (action.kind === 'insert') add(genreTag(action.genre), 'genre');
    return out;
  });
}

/** La stessa azione con i tag confermati in più. */
export function withTags(action: PlanAction, tags: string[]): PlanAction {
  if (!tags.length) return action;
  const merge = (current: string[]) => [...new Set([...current, ...tags])];
  if (action.kind === 'insert') return { ...action, track: { ...action.track, tags: merge(action.track.tags) } };
  if (action.kind === 'update') return { ...action, after: { ...action.after, tags: merge(action.after.tags) } };
  return action;
}

/** Nome di una playlist come tag: senza emoji né i separatori usati fra i tag. */
export function listNameTag(name: string): string {
  return name
    .replace(/[\p{Extended_Pictographic}\u{FE0F}\u{200D}]/gu, '')
    .replace(/[,|/]+/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .toLowerCase();
}
