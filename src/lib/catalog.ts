import { ARTISTS } from './artists';
import { seeded, shuffle } from './rng';
import { readJSON, writeJSON } from './storage';
import { baseTitle, isAlternateVersion, isRecord, normalize, primaryArtist } from './text';

/**
 * Catalogo musicale: iTunes Search API.
 * È pubblica e senza chiavi, quindi nel browser non c'è nessun segreto da
 * proteggere, e fornisce anteprime audio da 30 secondi.
 */
const API = 'https://itunes.apple.com/search';
const CACHE_PREFIX = 'icu:catalog:v1:';
const CACHE_TTL = 7 * 24 * 60 * 60 * 1000;
const MAX_PER_ARTIST = 40;

export interface Track {
  id: number;
  title: string;
  artist: string;
  previewUrl: string;
  artwork: string;
  url: string;
}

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

export function isTrack(value: unknown): value is Track {
  return (
    isRecord(value) &&
    typeof value.id === 'number' &&
    typeof value.title === 'string' &&
    typeof value.artist === 'string' &&
    typeof value.previewUrl === 'string' &&
    typeof value.artwork === 'string' &&
    typeof value.url === 'string'
  );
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

/** Brani più popolari di un artista (versioni originali, senza doppioni). */
export async function tracksByArtist(artist: string, signal?: AbortSignal): Promise<Track[]> {
  const key = CACHE_PREFIX + normalize(artist);
  const cached = readJSON(key, isCacheEntry);
  if (cached && Date.now() - cached.t < CACHE_TTL) return cached.tracks;
  let found: Track[];
  try {
    found = await query({ term: artist.replace(/_/g, ' '), attribute: 'artistTerm', limit: '100' }, signal);
  } catch (err) {
    // Meglio una cache scaduta che nessuna canzone.
    if (cached && err instanceof CatalogError) return cached.tracks;
    throw err;
  }
  const tracks = dedupe(found.filter((t) => byArtist(t, artist) && !isAlternateVersion(t.title))).slice(0, MAX_PER_ARTIST);
  if (tracks.length) writeJSON(key, { t: Date.now(), tracks } satisfies CacheEntry);
  return tracks;
}

/**
 * Sceglie una canzone in modo deterministico a partire dal seme: con la data
 * come seme tutti i giocatori ricevono la stessa "canzone del giorno", senza
 * bisogno di un database condiviso scrivibile dai client.
 */
export async function pickTrack(seed: string, signal?: AbortSignal): Promise<Track> {
  const rnd = seeded(seed);
  const order = shuffle(ARTISTS, rnd);
  const pick = rnd();
  for (const artist of order.slice(0, 5)) {
    const tracks = await tracksByArtist(artist, signal);
    const top = tracks.slice(0, 15);
    const track = top[Math.floor(pick * top.length)];
    if (track) return track;
  }
  throw new CatalogError('empty');
}

const searchCache = new Map<string, Track[]>();

/** Ricerca per il completamento automatico, limitata agli artisti del gioco. */
export async function searchTracks(term: string, signal?: AbortSignal): Promise<Track[]> {
  const key = normalize(term);
  if (key.length < 3) return [];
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
