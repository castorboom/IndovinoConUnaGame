import { auth } from '../party/firebase';

/** Brano come lo restituisce /api/spotify (vedi api/spotify.ts). */
export interface SpotifyTrack {
  id: string;
  name: string;
  artists: string[];
  isrc: string | null;
  year: number | null;
  durationMs: number;
  popularity: number | null;
  url: string;
}

export interface SpotifyClient {
  search(artist: string, title: string): Promise<SpotifyTrack[]>;
  track(idOrLink: string): Promise<SpotifyTrack | null>;
}

export async function spotifyStatus(): Promise<{ configured: boolean; ok: boolean }> {
  try {
    const res = await fetch('/api/spotify?op=status');
    if (!res.ok) return { configured: false, ok: false };
    return (await res.json()) as { configured: boolean; ok: boolean };
  } catch {
    return { configured: false, ok: false };
  }
}

const ERRORS: Record<string, string> = {
  'not-found': 'Playlist non trovata: controlla il link e che non sia privata.',
  editorial:
    'Questa playlist è creata da Spotify, che non ne rende leggibili i brani anche se è pubblica. Copiala in una tua: ⋯ → Aggiungi ad altra playlist → Nuova playlist, rendila pubblica e incolla quel link. Oppure, dall’app per computer, seleziona i brani (Ctrl+A), copiali (Ctrl+C) e incolla qui i link.',
  'spotify-401': 'Spotify non autorizza la lettura di questa playlist. Incolla i link dei singoli brani.',
  'spotify-403': 'Spotify non autorizza la lettura di questa playlist. Incolla i link dei singoli brani.',
  'not-configured': 'Spotify non è configurato sul server.',
};

const MAX_RETRIES = 4;

async function call<T>(params: Record<string, string>, attempt = 0): Promise<T> {
  const token = await auth?.currentUser?.getIdToken();
  if (!token) throw new Error('Accesso scaduto: rientra nel backoffice.');
  const res = await fetch(`/api/spotify?${new URLSearchParams(params)}`, { headers: { Authorization: `Bearer ${token}` } });
  if (res.status === 429) {
    // Con la quota esaurita il 429 non passa in pochi secondi: non si riprova all'infinito.
    if (attempt >= MAX_RETRIES) throw new Error('Spotify: troppe richieste, riprova più tardi.');
    await new Promise((r) => setTimeout(r, 5000));
    return call(params, attempt + 1);
  }
  if (!res.ok) {
    const body = (await res.json().catch(() => null)) as { error?: string } | null;
    throw new Error(ERRORS[body?.error ?? ''] ?? `Spotify: errore ${res.status}`);
  }
  return (await res.json()) as T;
}

export const spotifyClient: SpotifyClient = {
  search: async (artist, title) => (await call<{ tracks: SpotifyTrack[] }>({ op: 'search', artist, title })).tracks,
  track: async (id) => (await call<{ track: SpotifyTrack | null }>({ op: 'track', id })).track,
};

export interface SpotifyList {
  /** Nome della playlist; vuoto se sono stati incollati i link dei brani. */
  name: string;
  owner: string;
  tracks: SpotifyTrack[];
  /** Elementi non importabili: podcast, file locali, brani non più disponibili. */
  skipped: number;
}

/** Cosa c'è nel testo incollato: link a playlist o a singoli brani. */
export function parseSpotifyLinks(text: string): { playlists: string[]; tracks: string[] } {
  const ids = (kind: string) => [...new Set([...text.matchAll(new RegExp(`${kind}[/:]([A-Za-z0-9]{22})`, 'g'))].map((m) => m[1] as string))];
  return { playlists: ids('playlist'), tracks: ids('track') };
}

/** Legge una playlist, oppure i brani di cui sono stati incollati i link. */
export async function loadSpotifyList(text: string, onProgress: (done: number, total: number) => void): Promise<SpotifyList> {
  const { playlists, tracks: ids } = parseSpotifyLinks(text);
  if (playlists.length > 1) throw new Error('Importa una playlist alla volta: ognuna ha il suo tag.');
  const tracks: SpotifyTrack[] = [];
  const id = playlists[0];

  if (id) {
    const { playlist } = await call<{ playlist: { name: string; owner: string } }>({ op: 'playlist', id });
    let skipped = 0;
    let offset: number | null = 0;
    while (offset !== null) {
      const page: { tracks: SpotifyTrack[]; skipped: number; total: number; next: number | null } = await call({
        op: 'playlist-items',
        id,
        offset: String(offset),
      });
      tracks.push(...page.tracks);
      skipped += page.skipped;
      onProgress(page.next ?? page.total, page.total);
      offset = page.next;
    }
    return { name: playlist.name, owner: playlist.owner, tracks, skipped };
  }

  if (!ids.length) throw new Error('Non vedo link di Spotify: serve quello di una playlist (open.spotify.com/playlist/…) o quelli dei brani.');
  for (let i = 0; i < ids.length; i += 50) {
    tracks.push(...(await call<{ tracks: SpotifyTrack[] }>({ op: 'tracks', ids: ids.slice(i, i + 50).join(',') })).tracks);
    onProgress(Math.min(i + 50, ids.length), ids.length);
  }
  return { name: '', owner: '', tracks, skipped: ids.length - tracks.length };
}
