import {
  collection,
  doc,
  getDoc,
  getDocs,
  getFirestore,
  setDoc,
  writeBatch,
  type Firestore,
} from 'firebase/firestore/lite';
import type { Track } from '../lib/catalog';
import { artistId, type Difficulty } from './csv';
import {
  chunkDoc,
  isPublishedMeta,
  META_DOC,
  PUBLISHED_COLLECTION,
  type PublishedArtist,
  type PublishedMeta,
  type PublishedTrack,
} from '../lib/published';
import { isRecord } from '../lib/text';
import { get, ref, set } from 'firebase/database';
import type { TrackStats } from '../lib/stats';
import { db as rtdb, firebaseApp } from '../party/firebase';

/** L'unico account che può usare il backoffice (le regole di Firestore lo ripetono). */
export const ADMIN_EMAIL = 'castorboom@gmail.com';

/** «Da rivedere» resta fuori dal gioco finché non lo approvi. */
export type TrackStatus = 'pending' | 'approved' | 'rejected';

/** Come è stata trovata l'anteprima: certa (stesso artista e titolo) o da verificare. */
export type MatchQuality = 'exact' | 'uncertain';

export interface AdminTrack extends Track {
  status: TrackStatus;
  year?: number | undefined;
  difficulty?: Difficulty | undefined;
  /** Etichette libere (minuscole). */
  tags: string[];
  /** Temi del Party: ogni lista importata è un tema. */
  themes: string[];
  match?: MatchQuality | undefined;
  /** Dati Spotify, quando il brano è stato identificato lì. */
  isrc?: string | undefined;
  spotifyId?: string | undefined;
  popularity?: number | undefined;
}

/**
 * Un documento per artista, con i suoi brani dentro: caricare tutto il
 * backoffice costa una lettura per artista, non una per brano.
 */
export interface AdminArtist {
  id: string;
  name: string;
  enabled: boolean;
  /** Dal più popolare al meno popolare. */
  tracks: AdminTrack[];
  updatedAt: number;
}

const ARTISTS = 'artists';
const CHUNK_SIZE = 1000;

export const db: Firestore | null = firebaseApp ? getFirestore(firebaseApp) : null;

function need(): Firestore {
  if (!db) throw new Error('Firebase non è configurato');
  return db;
}

export { artistId };

const STATUSES: readonly unknown[] = ['pending', 'approved', 'rejected'];
const strings = (value: unknown): string[] => (Array.isArray(value) ? value.filter((v): v is string => typeof v === 'string') : []);

function toTrack(value: unknown): AdminTrack | null {
  if (!isRecord(value) || typeof value.id !== 'number' || !STATUSES.includes(value.status)) return null;
  return {
    ...(value as unknown as AdminTrack),
    tags: strings(value.tags),
    themes: strings(value.themes),
  };
}

function toArtist(id: string, data: unknown): AdminArtist | null {
  if (!isRecord(data) || typeof data.name !== 'string' || !Array.isArray(data.tracks)) return null;
  return {
    id,
    name: data.name,
    enabled: data.enabled !== false,
    tracks: data.tracks.map(toTrack).filter((t): t is AdminTrack => t !== null),
    updatedAt: typeof data.updatedAt === 'number' ? data.updatedAt : 0,
  };
}

export async function loadArtists(): Promise<AdminArtist[]> {
  const snap = await getDocs(collection(need(), ARTISTS));
  return snap.docs
    .map((d) => toArtist(d.id, d.data()))
    .filter((a): a is AdminArtist => a !== null)
    .sort((a, b) => a.name.localeCompare(b.name, 'it'));
}

export async function saveArtist(artist: AdminArtist): Promise<AdminArtist> {
  const next = { ...artist, updatedAt: Date.now() };
  const { id, ...data } = next;
  // Firestore non accetta campi undefined: il giro in JSON li toglie.
  await setDoc(doc(need(), ARTISTS, id), JSON.parse(JSON.stringify(data)) as Record<string, unknown>);
  return next;
}

async function readJsonDoc(col: string, id: string): Promise<unknown> {
  const snap = await getDoc(doc(need(), col, id));
  const data = snap.data();
  if (!data || typeof data.data !== 'string') return null;
  try {
    return JSON.parse(data.data) as unknown;
  } catch {
    return null;
  }
}

/** Statistiche anonime per brano (Realtime Database, leggibili solo dall'amministratore). */
export async function loadTrackStats(): Promise<Map<number, TrackStats>> {
  const out = new Map<number, TrackStats>();
  if (!rtdb) return out;
  const snap = await get(ref(rtdb, 'stats/tracks'));
  const value: unknown = snap.val();
  if (!isRecord(value)) return out;
  for (const [id, raw] of Object.entries(value)) {
    if (!isRecord(raw) || !/^\d+$/.test(id)) continue;
    const stats: TrackStats = {};
    for (const [k, v] of Object.entries(raw)) if (typeof v === 'number') stats[k as keyof TrackStats] = v;
    out.set(Number(id), stats);
  }
  return out;
}

export async function loadMeta(): Promise<PublishedMeta | null> {
  const meta = await readJsonDoc(PUBLISHED_COLLECTION, META_DOC);
  return isPublishedMeta(meta) ? meta : null;
}

export interface PublishResult {
  version: number;
  artists: number;
  tracks: number;
}

/** Pubblica gli artisti attivi e i brani approvati: da qui li legge il gioco. */
export async function publish(artists: AdminArtist[]): Promise<PublishResult> {
  const fs = need();
  const active = artists.filter((a) => a.enabled);
  const tracks: PublishedTrack[] = [];
  const published: PublishedArtist[] = [];
  for (const artist of active) {
    const approved = artist.tracks.filter((t) => t.status === 'approved');
    if (!approved.length) continue;
    published.push({ id: artist.id, name: artist.name });
    approved.forEach((t, rank) => {
      const { id, title, artist: name, previewUrl, artwork, url, year, difficulty, tags, themes } = t;
      tracks.push({
        id,
        title,
        artist: name,
        previewUrl,
        artwork,
        url,
        artistId: artist.id,
        rank,
        ...(year ? { year } : {}),
        ...(difficulty ? { difficulty } : {}),
        ...(tags.length ? { tags } : {}),
        ...(themes.length ? { themes } : {}),
      });
    });
  }
  if (tracks.length < 20) throw new Error('Servono almeno 20 brani approvati per pubblicare.');

  const previousMeta = await loadMeta();

  const version = Date.now();
  const chunks: PublishedTrack[][] = [];
  for (let i = 0; i < tracks.length; i += CHUNK_SIZE) chunks.push(tracks.slice(i, i + CHUNK_SIZE));

  // Prima i pezzi, poi il "puntatore": un giocatore non vede mai una versione a metà.
  for (const [i, chunk] of chunks.entries()) {
    await setDoc(doc(fs, PUBLISHED_COLLECTION, chunkDoc(version, i)), { data: JSON.stringify(chunk) });
  }
  const themeCounts = new Map<string, number>();
  for (const t of tracks) for (const name of t.themes ?? []) themeCounts.set(name, (themeCounts.get(name) ?? 0) + 1);
  const themes = [...themeCounts].map(([name, count]) => ({ name, count })).sort((x, y) => x.name.localeCompare(y.name, 'it'));
  const meta: PublishedMeta = { version, chunks: chunks.length, tracks: tracks.length, artists: published, themes };
  await setDoc(doc(fs, PUBLISHED_COLLECTION, META_DOC), { data: JSON.stringify(meta) });

  // Solo i brani del catalogo possono ricevere statistiche (regole del Realtime Database).
  if (rtdb) await set(ref(rtdb, 'catalogIds'), Object.fromEntries(tracks.map((t) => [String(t.id), true])));

  if (previousMeta) {
    const batch = writeBatch(fs);
    for (let i = 0; i < previousMeta.chunks; i++) batch.delete(doc(fs, PUBLISHED_COLLECTION, chunkDoc(previousMeta.version, i)));
    await batch.commit();
  }
  return { version, artists: published.length, tracks: tracks.length };
}
