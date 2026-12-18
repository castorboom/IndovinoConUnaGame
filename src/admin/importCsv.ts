import { CatalogError, searchItunes, songKey, type Track } from '../lib/catalog';
import { baseTitle, isAlternateVersion, normalize, primaryArtist } from '../lib/text';
import { artistId, type CsvRow } from './csv';
import type { SpotifyClient, SpotifyTrack } from './spotify';
import type { AdminArtist, AdminTrack, MatchQuality } from './store';

/** Riga da importare: da un file, o già identificata quando arriva da una playlist Spotify. */
export type ImportRow = CsvRow & { identified?: SpotifyTrack };

/** I brani di una playlist Spotify come righe da importare. */
export function spotifyRows(tracks: SpotifyTrack[]): ImportRow[] {
  return tracks.map((t, i) => ({
    line: i + 1,
    artist: spotifyArtist(t),
    title: t.name,
    year: undefined,
    difficulty: undefined,
    tags: [],
    spotify: t.url,
    identified: t,
  }));
}

/** L'anno più vecchio fra Spotify e iTunes: ristampe e raccolte portano sempre una data successiva. */
export function originalYear(...years: (number | null | undefined)[]): number | undefined {
  const known = years.filter((y): y is number => typeof y === 'number' && y >= 1900);
  return known.length ? Math.min(...known) : undefined;
}

/**
 * INSERT: aggiunge solo i brani nuovi; quelli già in catalogo non si toccano
 *         (ricevono solo il tag della lista, se indicato).
 * UPSERT: aggiunge i nuovi e aggiorna anno, difficoltà e tag di quelli
 *         esistenti con i valori presenti nel CSV (le celle vuote non cancellano).
 */
export type ImportMode = 'insert' | 'upsert';

export type PlanAction =
  | { kind: 'insert'; row: CsvRow; track: AdminTrack; artistId: string; artistName: string; genre?: string | undefined }
  | { kind: 'update'; row: CsvRow; artistId: string; trackId: number; before: AdminTrack; after: AdminTrack }
  | { kind: 'theme-only'; row: CsvRow; artistId: string; trackId: number; after: AdminTrack }
  | { kind: 'duplicate'; row: CsvRow }
  | { kind: 'not-found'; row: CsvRow; reason: string };

/** iTunes accetta ~20 richieste al minuto. */
export const LOOKUP_DELAY = 3500;
const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));

/** Sceglie il risultato iTunes che corrisponde alla riga: certo se artista e titolo coincidono. */
export function bestMatch(row: Pick<CsvRow, 'artist' | 'title'>, results: Track[]): { track: Track; match: MatchQuality } | null {
  const wantArtist = normalize(row.artist);
  const wantTitle = normalize(baseTitle(row.title));
  const sameArtist = (t: Track) => normalize(primaryArtist(t.artist)) === wantArtist || normalize(t.artist) === wantArtist;
  // Prima il titolo identico, poi le versioni originali, poi i remaster; live e remix per ultimi.
  const edition = (t: Track) =>
    normalize(t.title) === normalize(row.title) ? 0 : !isAlternateVersion(t.title) ? 1 : /remaster/i.test(t.title) ? 2 : 3;
  const originals = results.map((t, i) => ({ t, i })).sort((a, b) => edition(a.t) - edition(b.t) || a.i - b.i).map((x) => x.t);
  const exact = originals.find((t) => sameArtist(t) && normalize(baseTitle(t.title)) === wantTitle);
  if (exact) return { track: exact, match: 'exact' };
  const close = originals.find((t) => {
    const title = normalize(baseTitle(t.title));
    return sameArtist(t) && (title.includes(wantTitle) || wantTitle.includes(title));
  });
  if (close) return { track: close, match: 'uncertain' };
  const anyTitle = originals.find((t) => normalize(baseTitle(t.title)) === wantTitle);
  return anyTitle ? { track: anyTitle, match: 'uncertain' } : null;
}

/** Tolleranza sulla durata fra Spotify e iTunes per dire che è la stessa registrazione. */
const SAME_DURATION_MS = 3000;

/** Difficoltà proposta dalla popolarità Spotify (0-100): modificabile a mano. */
export function difficultyFromPopularity(popularity: number | null): 'facile' | 'media' | 'difficile' | undefined {
  if (popularity === null) return undefined;
  if (popularity >= 65) return 'facile';
  if (popularity >= 40) return 'media';
  return 'difficile';
}

const spotifyArtist = (t: SpotifyTrack) => t.artists[0] ?? '';

/** Il risultato Spotify che corrisponde alla riga (stesso artista e titolo), il più popolare. */
export function bestSpotify(row: Pick<CsvRow, 'artist' | 'title'>, results: SpotifyTrack[]): SpotifyTrack | null {
  const wantArtist = normalize(row.artist);
  const wantTitle = normalize(baseTitle(row.title));
  const byArtist = results.filter((t) => t.artists.some((a) => normalize(a) === wantArtist));
  const rank = (t: SpotifyTrack) => (isAlternateVersion(t.name) ? 1000 : 0) - (t.popularity ?? 0);
  const sorted = [...byArtist].sort((a, b) => rank(a) - rank(b));
  return (
    sorted.find((t) => normalize(baseTitle(t.name)) === wantTitle) ??
    sorted.find((t) => {
      const title = normalize(baseTitle(t.name));
      return title.includes(wantTitle) || wantTitle.includes(title);
    }) ??
    null
  );
}

/**
 * Anteprima iTunes per un brano identificato su Spotify: certa se artista e
 * titolo coincidono e la durata è la stessa (±3 s), così live e remix con lo
 * stesso titolo non passano.
 */
export function matchSpotifyOnItunes(sp: SpotifyTrack, results: Track[]): { track: Track; match: MatchQuality } | null {
  const wantArtist = normalize(spotifyArtist(sp));
  const wantTitle = normalize(baseTitle(sp.name));
  const candidates = results.filter(
    (t) =>
      (normalize(primaryArtist(t.artist)) === wantArtist || normalize(t.artist) === wantArtist) &&
      normalize(baseTitle(t.title)) === wantTitle,
  );
  const gap = (t: Track) => (t.durationMs && sp.durationMs ? Math.abs(t.durationMs - sp.durationMs) : Infinity);
  const closest = [...candidates].sort((a, b) => gap(a) - gap(b))[0];
  if (closest) return { track: closest, match: gap(closest) <= SAME_DURATION_MS ? 'exact' : 'uncertain' };
  const fallback = bestMatch({ artist: spotifyArtist(sp), title: sp.name }, results);
  return fallback ? { track: fallback.track, match: 'uncertain' } : null;
}

/** Il tag della lista (es. il nome del file), aggiunto a tutte le righe importate. */
function withTheme(track: AdminTrack, listTag: string): AdminTrack {
  const tag = listTag.trim().toLowerCase();
  return tag && !track.tags.includes(tag) ? { ...track, tags: [...track.tags, tag] } : track;
}

function withRow(track: AdminTrack, row: CsvRow, theme: string, overwrite: boolean): AdminTrack {
  return withTheme(
    {
    ...track,
    year: overwrite && row.year ? row.year : (track.year ?? row.year),
    difficulty: overwrite && row.difficulty ? row.difficulty : (track.difficulty ?? row.difficulty),
    tags: overwrite && row.tags.length ? row.tags : track.tags.length ? track.tags : row.tags,
    },
    theme,
  );
}

/**
 * Prepara l'import senza scrivere nulla: per le righe nuove cerca l'anteprima
 * su iTunes (una richiesta ogni ~3,5 s). Il risultato si mostra in anteprima
 * e si applica con applyPlan.
 */
export async function planImport(
  rows: ImportRow[],
  artists: AdminArtist[],
  mode: ImportMode,
  theme: string,
  onProgress: (done: number, total: number) => void,
  shouldStop: () => boolean,
  spotify: SpotifyClient | null = null,
): Promise<PlanAction[]> {
  const existing = new Map<string, { artist: AdminArtist; track: AdminTrack }>();
  for (const artist of artists) for (const track of artist.tracks) existing.set(songKey(track), { artist, track });

  const seen = new Set<string>();
  const plan: PlanAction[] = [];
  let lookups = 0;
  for (const [i, row] of rows.entries()) {
    if (shouldStop()) break;
    onProgress(i, rows.length);
    const key = songKey(row);
    if (seen.has(key)) {
      plan.push({ kind: 'duplicate', row });
      continue;
    }
    seen.add(key);

    const found = existing.get(key);
    if (found) {
      if (mode === 'upsert') {
        const after = withRow(found.track, row, theme, true);
        plan.push({ kind: 'update', row, artistId: found.artist.id, trackId: found.track.id, before: found.track, after });
      } else {
        plan.push({ kind: 'theme-only', row, artistId: found.artist.id, trackId: found.track.id, after: withTheme(found.track, theme) });
      }
      continue;
    }

    // 1) Spotify identifica il brano (dal link del file o cercando artista e titolo).
    let sp: SpotifyTrack | null = row.identified ?? null;
    if (spotify && !sp) {
      try {
        if (row.spotify) sp = await spotify.track(row.spotify);
        sp ??= bestSpotify(row, await spotify.search(row.artist, baseTitle(row.title)));
      } catch {
        sp = null; // Spotify non risponde: si prosegue solo con iTunes
      }
    }

    // 2) iTunes fornisce l'anteprima audio.
    if (lookups++) await wait(LOOKUP_DELAY);
    const term = sp ? `${spotifyArtist(sp)} ${baseTitle(sp.name)}` : `${row.artist} ${baseTitle(row.title)}`;
    let results: Track[];
    try {
      results = await searchItunes(term);
    } catch (err) {
      if (err instanceof CatalogError && err.kind === 'rate') {
        await wait(60_000);
        results = await searchItunes(term).catch(() => []);
      } else {
        plan.push({ kind: 'not-found', row, reason: 'errore di rete' });
        continue;
      }
    }
    const best = sp ? matchSpotifyOnItunes(sp, results) : bestMatch(row, results);
    if (!best) {
      plan.push({ kind: 'not-found', row, reason: sp ? 'su Spotify c’è, ma senza anteprima su iTunes' : 'nessuna anteprima su iTunes' });
      continue;
    }
    // Il brano trovato potrebbe essere già in catalogo con un titolo leggermente diverso.
    const already = existing.get(songKey(best.track));
    if (already) {
      plan.push(
        mode === 'upsert'
          ? { kind: 'update', row, artistId: already.artist.id, trackId: already.track.id, before: already.track, after: withRow(already.track, row, theme, true) }
          : { kind: 'theme-only', row, artistId: already.artist.id, trackId: already.track.id, after: withTheme(already.track, theme) },
      );
      continue;
    }
    const { durationMs: _duration, genre, releaseYear, ...preview } = best.track;
    void _duration;
    const base: AdminTrack = {
      ...preview,
      status: 'pending',
      tags: [],
      themes: [],
      match: best.match,
      year: originalYear(sp?.year, best.match === 'exact' ? releaseYear : undefined),
      difficulty: difficultyFromPopularity(sp?.popularity ?? null),
      isrc: sp?.isrc ?? undefined,
      spotifyId: sp?.id,
      popularity: sp?.popularity ?? undefined,
    };
    const track = withRow(base, row, theme, true);
    plan.push({ kind: 'insert', row, track, artistId: artistId(row.artist), artistName: row.artist, genre });
  }
  onProgress(rows.length, rows.length);
  return plan;
}

/** Applica il piano agli artisti; restituisce solo quelli modificati, da salvare. */
export function applyPlan(plan: PlanAction[], artists: AdminArtist[]): AdminArtist[] {
  const byId = new Map(artists.map((a) => [a.id, { ...a, tracks: [...a.tracks] }]));
  const touched = new Set<string>();
  for (const action of plan) {
    if (action.kind === 'insert') {
      let artist = byId.get(action.artistId);
      if (!artist) {
        artist = { id: action.artistId, name: action.artistName, enabled: true, tracks: [], updatedAt: 0 };
        byId.set(artist.id, artist);
      }
      if (!artist.tracks.some((t) => t.id === action.track.id)) artist.tracks.push(action.track);
      touched.add(artist.id);
    } else if (action.kind === 'update' || action.kind === 'theme-only') {
      const artist = byId.get(action.artistId);
      if (!artist) continue;
      artist.tracks = artist.tracks.map((t) => (t.id === action.trackId ? action.after : t));
      touched.add(artist.id);
    }
  }
  return [...touched].map((id) => byId.get(id)).filter((a): a is AdminArtist => a !== undefined);
}
