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
import { dayKey } from '../classic/game';
import { pickFromCatalog, pickLegacy, type Track } from '../lib/catalog';
import {
  chunkDoc,
  isDailySchedule,
  isPublishedMeta,
  META_DOC,
  PUBLISHED_COLLECTION,
  type DailySchedule,
  type PublishedArtist,
  type PublishedMeta,
  type PublishedTrack,
} from '../lib/published';
import { isRecord, normalize } from '../lib/text';
import { firebaseApp } from '../party/firebase';

/** L'unico account che può usare il backoffice (le regole di Firestore lo ripetono). */
export const ADMIN_EMAIL = 'castorboom@gmail.com';

export type TrackStatus = 'approved' | 'rejected';

export interface AdminTrack extends Track {
  status: TrackStatus;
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
const CONFIG = 'config';
const DAILY_DOC = 'daily';
const CHUNK_SIZE = 1000;
const SCHEDULE_DAYS = 60;
const KEEP_PAST_DAYS = 30;

export const db: Firestore | null = firebaseApp ? getFirestore(firebaseApp) : null;

function need(): Firestore {
  if (!db) throw new Error('Firebase non è configurato');
  return db;
}

export function artistId(name: string): string {
  return normalize(name).replace(/ /g, '-');
}

function isAdminTrack(value: unknown): value is AdminTrack {
  return isRecord(value) && typeof value.id === 'number' && (value.status === 'approved' || value.status === 'rejected');
}

function toArtist(id: string, data: unknown): AdminArtist | null {
  if (!isRecord(data) || typeof data.name !== 'string' || !Array.isArray(data.tracks)) return null;
  return {
    id,
    name: data.name,
    enabled: data.enabled !== false,
    tracks: data.tracks.filter(isAdminTrack),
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
  await setDoc(doc(need(), ARTISTS, id), data);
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

export async function loadMeta(): Promise<PublishedMeta | null> {
  const meta = await readJsonDoc(PUBLISHED_COLLECTION, META_DOC);
  return isPublishedMeta(meta) ? meta : null;
}

function addDays(key: string, days: number): string {
  const d = new Date(Number(key.slice(0, 4)), Number(key.slice(4, 6)) - 1, Number(key.slice(6, 8)));
  d.setDate(d.getDate() + days);
  return dayKey(d);
}

/**
 * Calendario della canzone del giorno: oggi e i giorni passati non cambiano
 * mai (chi sta giocando non vede cambiare la canzone), i giorni futuri si
 * ricalcolano solo se il brano previsto non è più nel catalogo.
 */
async function buildSchedule(
  previous: DailySchedule | null,
  catalog: { artists: PublishedArtist[]; tracks: PublishedTrack[] },
): Promise<DailySchedule> {
  const today = dayKey();
  const oldest = addDays(today, -KEEP_PAST_DAYS);
  const byId = new Map(catalog.tracks.map((t) => [t.id, t]));
  const schedule: DailySchedule = {};

  for (const [date, track] of Object.entries(previous ?? {})) {
    if (date < oldest) continue;
    if (date <= today) schedule[date] = track;
    else {
      const current = byId.get(track.id);
      if (current) schedule[date] = current;
    }
  }

  if (!schedule[today]) {
    // Primo calendario: oggi resta la canzone che i giocatori stanno già vedendo.
    if (!previous) {
      try {
        const legacy = await pickLegacy(today);
        schedule[today] = byId.get(legacy.id) ?? { ...legacy, artistId: artistId(legacy.artist), rank: 0 };
      } catch {
        /* iTunes non risponde: si sceglie dal catalogo */
      }
    }
    const fallback = schedule[today] ?? pickFromCatalog(catalog, today);
    if (fallback) schedule[today] = fallback;
  }

  const used = new Set(Object.values(schedule).map((t) => t.id));
  for (let i = 1; i <= SCHEDULE_DAYS; i++) {
    const date = addDays(today, i);
    if (schedule[date]) continue;
    for (let n = 0; n < 30; n++) {
      const track = pickFromCatalog(catalog, n ? `${date}:${n}` : date);
      if (!track) break;
      if (used.has(track.id) && n < 29) continue;
      schedule[date] = track;
      used.add(track.id);
      break;
    }
  }
  return schedule;
}

export interface PublishResult {
  version: number;
  artists: number;
  tracks: number;
  today: PublishedTrack | undefined;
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
      const { status, ...track } = t;
      void status;
      tracks.push({ ...track, artistId: artist.id, rank });
    });
  }
  if (tracks.length < 20) throw new Error('Servono almeno 20 brani approvati per pubblicare.');

  const previousMeta = await loadMeta();
  const previousDaily = await readJsonDoc(CONFIG, DAILY_DOC);
  const daily = await buildSchedule(isDailySchedule(previousDaily) ? previousDaily : null, { artists: published, tracks });

  const version = Date.now();
  const chunks: PublishedTrack[][] = [];
  for (let i = 0; i < tracks.length; i += CHUNK_SIZE) chunks.push(tracks.slice(i, i + CHUNK_SIZE));

  // Prima i pezzi, poi il "puntatore": un giocatore non vede mai una versione a metà.
  for (const [i, chunk] of chunks.entries()) {
    await setDoc(doc(fs, PUBLISHED_COLLECTION, chunkDoc(version, i)), { data: JSON.stringify(chunk) });
  }
  await setDoc(doc(fs, CONFIG, DAILY_DOC), { data: JSON.stringify(daily) });
  const meta: PublishedMeta = { version, chunks: chunks.length, tracks: tracks.length, artists: published, daily };
  await setDoc(doc(fs, PUBLISHED_COLLECTION, META_DOC), { data: JSON.stringify(meta) });

  if (previousMeta) {
    const batch = writeBatch(fs);
    for (let i = 0; i < previousMeta.chunks; i++) batch.delete(doc(fs, PUBLISHED_COLLECTION, chunkDoc(previousMeta.version, i)));
    await batch.commit();
  }
  return { version, artists: published.length, tracks: tracks.length, today: daily[dayKey()] };
}
