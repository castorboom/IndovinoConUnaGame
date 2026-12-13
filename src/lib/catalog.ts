import { ARTISTS } from './artists';
import { isTrack, type Track } from './catalog-types';
import { loadPublished, type PublishedCatalog, type PublishedTrack } from './published';
import { seeded, shuffle } from './rng';
import { readJSON, writeJSON } from './storage';
import { baseTitle, isAlternateVersion, isRecord, normalize, primaryArtist } from './text';

export { isTrack, type Track };

/**
 * Catalogo musicale.
 * 1. Catalogo curato dal backoffice e pubblicato (vedi published.ts).
 * 2. Riserva: iTunes Search API, pubblica e senza chiavi, con anteprime da 30 s.
 */
const API = 'https://itunes.apple.com/search';
const CACHE_PREFIX = 'icu:catalog:v1:';
const CACHE_TTL = 7 * 24 * 60 * 60 * 1000;
const MAX_PER_ARTIST = 40;

export class CatalogError extends Error {
  constructor(readonly kind: 'rate' | 'network' | 'empty') {
    super(kind);
    this.name = 'CatalogError';
  }
}

const ARTIST_SET = new Set(ARTISTS.map(normalize));

export function httpsUrl(value: unknown, hosts: readonly string[]): string | null {
  if (typeof value !== 'string') return null;
  try {
    const url = new URL(value);
    if (url.protocol !== 'https:') return null;
    return hosts.some((h) => url.hostname === h || url.hostname.endsWith(`.${h}`)) ? url.href : null;
  } catch {
    return null;
  }
}

/** Valida un risultato dell'API: tutto ciò che arriva dalla rete è non fidato. */
export function parseTrack(raw: unknown): Track | null {
  if (!isRecord(raw) || raw.kind !== 'song') return null;
  const { trackId, trackName, artistName } = raw;
  if (typeof trackId !== 'number' || typeof trackName !== 'string' || typeof artistName !== 'string') return null;
  if (!trackName.trim() || !artistName.trim() || trackName.length > 200 || artistName.length > 200) return null;
  const previewUrl = httpsUrl(raw.previewUrl, ['apple.com', 'mzstatic.com']);
  if (!previewUrl) return null;
  const artwork = httpsUrl(raw.artworkUrl100, ['mzstatic.com']) ?? '';
  return {
    id: trackId,
    title: trackName.trim(),
    artist: artistName.trim(),
    previewUrl,
    artwork: artwork.replace(/\/\d+x\d+bb\./, '/600x600bb.'),
    url: httpsUrl(raw.trackViewUrl, ['apple.com']) ?? '',
  };
}

export function trackLabel(track: Pick<Track, 'artist' | 'title'>): string {
  return `${track.artist} – ${track.title}`;
}

function songKey(track: Pick<Track, 'artist' | 'title'>): string {
  return `${normalize(primaryArtist(track.artist))}|${normalize(baseTitle(track.title))}`;
}

/** Stessa canzone anche se in edizioni diverse (album, remaster, …). */
export function sameSong(a: Pick<Track, 'id' | 'artist' | 'title'>, b: Pick<Track, 'id' | 'artist' | 'title'>): boolean {
  return a.id === b.id || songKey(a) === songKey(b);
}

function byArtist(track: Track, artist: string): boolean {
  const wanted = normalize(artist);
  return normalize(track.artist) === wanted || normalize(primaryArtist(track.artist)) === wanted;
}

function inRoster(track: Track): boolean {
  return ARTIST_SET.has(normalize(track.artist)) || ARTIST_SET.has(normalize(primaryArtist(track.artist)));
}

function dedupe(tracks: Track[]): Track[] {
  const seen = new Set<string>();
  return tracks.filter((t) => {
    const key = songKey(t);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

async function query(params: Record<string, string>, signal?: AbortSignal): Promise<Track[]> {
  const search = new URLSearchParams({ country: 'IT', media: 'music', entity: 'song', ...params });
  let res: Response;
  try {
    res = await fetch(`${API}?${search}`, { signal, credentials: 'omit', referrerPolicy: 'no-referrer' });
  } catch (err) {
    if (signal?.aborted) throw err;
    throw new CatalogError('network');
  }
  if (res.status === 403 || res.status === 429) throw new CatalogError('rate');
  if (!res.ok) throw new CatalogError('network');
  const body: unknown = await res.json().catch(() => null);
  const results = isRecord(body) && Array.isArray(body.results) ? body.results : [];
  return results.map(parseTrack).filter((t): t is Track => t !== null);
}

interface CacheEntry {
  t: number;
  tracks: Track[];
}

function isCacheEntry(value: unknown): value is CacheEntry {
  return isRecord(value) && typeof value.t === 'number' && Array.isArray(value.tracks) && value.tracks.every(isTrack);
}

/**
 * Brani più popolari di un artista su iTunes (versioni originali, senza
 * doppioni), nell'ordine di iTunes. Usata anche dal backoffice per l'import.
 */
export async function fetchArtistTracks(artist: string, limit = MAX_PER_ARTIST, signal?: AbortSignal): Promise<Track[]> {
  const found = await query({ term: artist.replace(/_/g, ' '), attribute: 'artistTerm', limit: '200' }, signal);
  return dedupe(found.filter((t) => byArtist(t, artist) && !isAlternateVersion(t.title))).slice(0, limit);
}

/** Brani di un artista del catalogo pubblicato, dal più popolare. */
export function publishedByArtist(catalog: Pick<PublishedCatalog, 'tracks'>, artistId: string): PublishedTrack[] {
  return catalog.tracks.filter((t) => t.artistId === artistId).sort((a, b) => a.rank - b.rank || a.id - b.id);
}

function findArtist(catalog: PublishedCatalog, name: string) {
  const wanted = normalize(name);
  return catalog.artists.find((a) => normalize(a.name) === wanted || a.id === name);
}

/** Artisti in gioco: quelli del catalogo pubblicato, o l'elenco di riserva. */
export async function gameArtists(signal?: AbortSignal): Promise<string[]> {
  const catalog = await loadPublished(signal);
  return catalog?.artists.length ? catalog.artists.map((a) => a.name) : [...ARTISTS];
}

/** Brani più popolari di un artista (versioni originali, senza doppioni). */
export async function tracksByArtist(artist: string, signal?: AbortSignal): Promise<Track[]> {
  const catalog = await loadPublished(signal);
  const known = catalog && findArtist(catalog, artist);
  if (catalog && known) return publishedByArtist(catalog, known.id);
  return legacyByArtist(artist, signal);
}

async function legacyByArtist(artist: string, signal?: AbortSignal): Promise<Track[]> {
  const key = CACHE_PREFIX + normalize(artist);
  const cached = readJSON(key, isCacheEntry);
  if (cached && Date.now() - cached.t < CACHE_TTL) return cached.tracks;
  let tracks: Track[];
  try {
    tracks = await fetchArtistTracks(artist, MAX_PER_ARTIST, signal);
  } catch (err) {
    // Meglio una cache scaduta che nessuna canzone.
    if (cached && err instanceof CatalogError) return cached.tracks;
    throw err;
  }
  if (tracks.length) writeJSON(key, { t: Date.now(), tracks } satisfies CacheEntry);
  return tracks;
}

/**
 * Sceglie una canzone in modo deterministico a partire dal seme: con la data
 * come seme tutti i giocatori ricevono la stessa "canzone del giorno", senza
 * bisogno di un database condiviso scrivibile dai client. Col catalogo
 * pubblicato la scelta non dipende più dall'ordine dei risultati di iTunes.
 */
export async function pickTrack(seed: string, signal?: AbortSignal): Promise<Track> {
  const catalog = await loadPublished(signal);
  const scheduled = catalog?.daily[seed];
  if (scheduled) return scheduled;
  if (catalog?.tracks.length) {
    const track = pickFromCatalog(catalog, seed);
    if (track) return track;
  }
  return pickLegacy(seed, signal);
}

/** Scelta deterministica dal catalogo pubblicato (indipendente dall'ordine di pubblicazione). */
export function pickFromCatalog(catalog: Pick<PublishedCatalog, 'artists' | 'tracks'>, seed: string): PublishedTrack | null {
  const rnd = seeded(seed);
  const artists = [...catalog.artists].sort((a, b) => a.id.localeCompare(b.id));
  const order = shuffle(artists, rnd);
  const pick = rnd();
  for (const artist of order.slice(0, 10)) {
    const top = publishedByArtist(catalog, artist.id).slice(0, 15);
    const track = top[Math.floor(pick * top.length)];
    if (track) return track;
  }
  return null;
}

/** Algoritmo storico, solo su iTunes: serve quando non c'è un catalogo pubblicato. */
export async function pickLegacy(seed: string, signal?: AbortSignal): Promise<Track> {
  const rnd = seeded(seed);
  const order = shuffle(ARTISTS, rnd);
  const pick = rnd();
  for (const artist of order.slice(0, 5)) {
    const tracks = await legacyByArtist(artist, signal);
    const top = tracks.slice(0, 15);
    const track = top[Math.floor(pick * top.length)];
    if (track) return track;
  }
  throw new CatalogError('empty');
}

/** Ricerca nel catalogo pubblicato: ogni parola digitata deve comparire in titolo o artista. */
export function searchPublished(catalog: PublishedCatalog, term: string): Track[] {
  const words = normalize(term).split(' ').filter(Boolean);
  if (!words.length) return [];
  const scored = catalog.tracks
    .map((t) => {
      const title = normalize(t.title);
      const hay = `${title} ${normalize(t.artist)}`;
      if (!words.every((w) => hay.includes(w))) return null;
      const score = (title.startsWith(words[0] ?? '') ? 0 : 1) * 1000 + t.rank;
      return { t, score };
    })
    .filter((x): x is { t: PublishedTrack; score: number } => x !== null)
    .sort((a, b) => a.score - b.score)
    .map((x) => x.t);
  return dedupe(scored)
    .map((t) => ({ ...t, title: baseTitle(t.title) }))
    .slice(0, 12);
}

const searchCache = new Map<string, Track[]>();

/** Ricerca per il completamento automatico, limitata agli artisti del gioco. */
export async function searchTracks(term: string, signal?: AbortSignal): Promise<Track[]> {
  const key = normalize(term);
  if (key.length < 3) return [];
  const catalog = await loadPublished(signal);
  if (catalog?.tracks.length) return searchPublished(catalog, term);
  const hit = searchCache.get(key);
  if (hit) return hit;
  const found = await query({ term: term.trim().slice(0, 80), limit: '50' }, signal);
  // Una sola riga per canzone: album, remaster e versioni live diverse dello
  // stesso brano vengono fuse e mostrate col titolo "pulito", così non serve
  // azzeccare anche l'edizione giusta (vedi sameSong).
  const tracks = dedupe(found.filter(inRoster))
    .map((t) => ({ ...t, title: baseTitle(t.title) }))
    .slice(0, 12);
  searchCache.set(key, tracks);
  return tracks;
}
