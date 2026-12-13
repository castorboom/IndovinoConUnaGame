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

async function call<T>(params: Record<string, string>): Promise<T> {
  const token = await auth?.currentUser?.getIdToken();
  if (!token) throw new Error('Accesso scaduto: rientra nel backoffice.');
  const res = await fetch(`/api/spotify?${new URLSearchParams(params)}`, { headers: { Authorization: `Bearer ${token}` } });
  if (res.status === 429) {
    await new Promise((r) => setTimeout(r, 5000));
    return call(params);
  }
  if (!res.ok) throw new Error(`Spotify: errore ${res.status}`);
  return (await res.json()) as T;
}

export const spotifyClient: SpotifyClient = {
  search: async (artist, title) => (await call<{ tracks: SpotifyTrack[] }>({ op: 'search', artist, title })).tracks,
  track: async (id) => (await call<{ track: SpotifyTrack | null }>({ op: 'track', id })).track,
};
