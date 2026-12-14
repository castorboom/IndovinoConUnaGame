import { isTrack, type Track } from './catalog-types';
import { readJSON, writeJSON } from './storage';
import { isRecord } from './text';

/**
 * Catalogo curato dal backoffice e "pubblicato" in Firestore (`published/*`).
 *
 * Il gioco lo legge con la REST API di Firestore (niente SDK nel bundle) e lo
 * tiene in localStorage: controlla al massimo una volta l'ora se c'è una
 * versione nuova, così ogni giocatore costa ~1 lettura per sessione.
 * Se il catalogo non esiste o non si raggiunge, il gioco torna a iTunes.
 */

export interface PublishedTrack extends Track {
  /** Chiave dell'artista nel backoffice (es. "vasco-rossi"). */
  artistId: string;
  /** Posizione nella popolarità dell'artista: 0 = più popolare. */
  rank: number;
  year?: number;
  difficulty?: 'facile' | 'media' | 'difficile';
  tags?: string[];
  /** Temi del Party a cui appartiene (nomi delle liste importate). */
  themes?: string[];
}

export interface PublishedTheme {
  name: string;
  count: number;
}

export interface PublishedArtist {
  id: string;
  name: string;
}

export interface PublishedCatalog {
  version: number;
  artists: PublishedArtist[];
  tracks: PublishedTrack[];
}

export interface PublishedMeta {
  version: number;
  chunks: number;
  tracks: number;
  artists: PublishedArtist[];
  themes?: PublishedTheme[];
}

const CACHE_KEY = 'icu:published:v1';
/** Ogni quanto ricontrollare se c'è una versione nuova (una lettura del solo «meta»). */
const CHECK_EVERY = 5 * 60 * 1000;

export const PUBLISHED_COLLECTION = 'published';
export const META_DOC = 'meta';
export const chunkDoc = (version: number, index: number) => `chunk-${version}-${index}`;

export function isPublishedTrack(value: unknown): value is PublishedTrack {
  return isTrack(value) && isRecord(value) && typeof value.artistId === 'string' && typeof value.rank === 'number';
}

function isArtist(value: unknown): value is PublishedArtist {
  return isRecord(value) && typeof value.id === 'string' && typeof value.name === 'string';
}

export function isPublishedMeta(value: unknown): value is PublishedMeta {
  return (
    isRecord(value) &&
    typeof value.version === 'number' &&
    typeof value.chunks === 'number' &&
    typeof value.tracks === 'number' &&
    Array.isArray(value.artists) &&
    value.artists.every(isArtist)
  );
}

interface CacheEntry {
  checkedAt: number;
  catalog: PublishedCatalog;
}

function isCatalog(value: unknown): value is PublishedCatalog {
  return (
    isRecord(value) &&
    typeof value.version === 'number' &&
    Array.isArray(value.artists) &&
    value.artists.every(isArtist) &&
    Array.isArray(value.tracks) &&
    value.tracks.every(isPublishedTrack)
  );
}

function isCacheEntry(value: unknown): value is CacheEntry {
  return isRecord(value) && typeof value.checkedAt === 'number' && isCatalog(value.catalog);
}

/** Ogni documento pubblicato ha un solo campo `data`: il JSON come stringa. */
async function readDoc(id: string, signal?: AbortSignal): Promise<unknown> {
  const project = import.meta.env.VITE_FIREBASE_PROJECT_ID as string | undefined;
  if (!project) return null;
  const url = `https://firestore.googleapis.com/v1/projects/${encodeURIComponent(project)}/databases/(default)/documents/${PUBLISHED_COLLECTION}/${encodeURIComponent(id)}`;
  const res = await fetch(url, { signal, credentials: 'omit', referrerPolicy: 'no-referrer' });
  if (!res.ok) return null;
  const body: unknown = await res.json().catch(() => null);
  const fields = isRecord(body) && isRecord(body.fields) ? body.fields : null;
  const data = fields && isRecord(fields.data) ? fields.data.stringValue : null;
  if (typeof data !== 'string') return null;
  try {
    return JSON.parse(data) as unknown;
  } catch {
    return null;
  }
}

let memory: PublishedCatalog | null = null;
let pending: Promise<PublishedCatalog | null> | null = null;

async function refresh(cached: CacheEntry | null): Promise<PublishedCatalog | null> {
  const meta = await readDoc(META_DOC);
  if (!isPublishedMeta(meta)) return cached?.catalog ?? null;
  if (cached && cached.catalog.version === meta.version) {
    writeJSON(CACHE_KEY, { checkedAt: Date.now(), catalog: cached.catalog } satisfies CacheEntry);
    return cached.catalog;
  }
  const tracks: PublishedTrack[] = [];
  for (let i = 0; i < meta.chunks; i++) {
    const chunk = await readDoc(chunkDoc(meta.version, i));
    if (!Array.isArray(chunk)) return cached?.catalog ?? null;
    tracks.push(...chunk.filter(isPublishedTrack));
  }
  const catalog: PublishedCatalog = { version: meta.version, artists: meta.artists, tracks };
  if (tracks.length) writeJSON(CACHE_KEY, { checkedAt: Date.now(), catalog } satisfies CacheEntry);
  return tracks.length ? catalog : (cached?.catalog ?? null);
}

/**
 * Il catalogo pubblicato, o null se non c'è (si usa allora iTunes). Non lancia mai.
 * La richiesta di rete è condivisa fra tutti i chiamanti, quindi non usa il loro
 * AbortSignal: se il primo componente si smonta, gli altri la ricevono comunque.
 */
export async function loadPublished(signal?: AbortSignal, fresh = false): Promise<PublishedCatalog | null> {
  void signal;
  if (memory && !fresh) return memory;
  const cached = readJSON(CACHE_KEY, isCacheEntry);
  if (!fresh && cached && Date.now() - cached.checkedAt < CHECK_EVERY) return (memory = cached.catalog);
  pending ??= refresh(cached)
    .catch(() => cached?.catalog ?? null)
    .finally(() => {
      pending = null;
    });
  const catalog = await pending;
  if (catalog) memory = catalog;
  return catalog;
}

/** Solo per i test. */
export function resetPublishedCache(): void {
  memory = null;
  pending = null;
}
