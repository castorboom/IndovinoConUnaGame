import { createRemoteJWKSet, jwtVerify } from 'jose';

/**
 * Proxy verso la Web API di Spotify per il backoffice.
 *
 * Le credenziali (SPOTIFY_CLIENT_ID / SPOTIFY_CLIENT_SECRET) restano qui sul
 * server; il browser deve presentare il token Firebase dell'amministratore.
 *
 *   GET /api/spotify?op=status                        → { configured, ok } (senza accesso)
 *   GET /api/spotify?op=search&artist=…&title=…       → { tracks: SpotifyTrack[] }
 *   GET /api/spotify?op=track&id=<id o link>          → { track: SpotifyTrack | null }
 */

const PROJECT_ID = process.env.FIREBASE_PROJECT_ID ?? 'headrdleitalialoris';
const ADMIN_EMAIL = process.env.ADMIN_EMAIL ?? 'castorboom@gmail.com';
const MARKET = 'IT';

const googleKeys = createRemoteJWKSet(
  new URL('https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com'),
);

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

const json = (body: unknown, status = 200) =>
  new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json; charset=utf-8', 'Cache-Control': 'no-store' },
  });

async function isAdmin(request: Request): Promise<boolean> {
  const token = /^Bearer (.+)$/.exec(request.headers.get('authorization') ?? '')?.[1];
  if (!token) return false;
  try {
    const { payload } = await jwtVerify(token, googleKeys, {
      issuer: `https://securetoken.google.com/${PROJECT_ID}`,
      audience: PROJECT_ID,
    });
    return payload.email === ADMIN_EMAIL && payload.email_verified === true;
  } catch {
    return false;
  }
}

let cached: { token: string; expires: number } | null = null;

async function spotifyToken(): Promise<string> {
  if (cached && cached.expires > Date.now() + 60_000) return cached.token;
  const id = process.env.SPOTIFY_CLIENT_ID;
  const secret = process.env.SPOTIFY_CLIENT_SECRET;
  if (!id || !secret) throw new Error('not-configured');
  const res = await fetch('https://accounts.spotify.com/api/token', {
    method: 'POST',
    headers: {
      Authorization: `Basic ${Buffer.from(`${id}:${secret}`).toString('base64')}`,
      'Content-Type': 'application/x-www-form-urlencoded',
    },
    body: 'grant_type=client_credentials',
  });
  if (!res.ok) throw new Error(`token-${res.status}`);
  const body = (await res.json()) as { access_token: string; expires_in: number };
  cached = { token: body.access_token, expires: Date.now() + body.expires_in * 1000 };
  return cached.token;
}

async function spotify(path: string): Promise<unknown> {
  const res = await fetch(`https://api.spotify.com/v1${path}`, { headers: { Authorization: `Bearer ${await spotifyToken()}` } });
  if (res.status === 404) return null;
  if (res.status === 429) throw new Error('rate');
  if (!res.ok) throw new Error(`spotify-${res.status}`);
  return res.json();
}

type Raw = {
  id?: unknown;
  name?: unknown;
  artists?: { name?: unknown }[];
  external_ids?: { isrc?: unknown };
  album?: { release_date?: unknown };
  duration_ms?: unknown;
  popularity?: unknown;
  external_urls?: { spotify?: unknown };
};

function toTrack(raw: unknown): SpotifyTrack | null {
  const t = raw as Raw | null;
  if (!t || typeof t.id !== 'string' || typeof t.name !== 'string') return null;
  const year = typeof t.album?.release_date === 'string' ? Number(t.album.release_date.slice(0, 4)) : NaN;
  return {
    id: t.id,
    name: t.name,
    artists: (t.artists ?? []).map((a) => a.name).filter((n): n is string => typeof n === 'string'),
    isrc: typeof t.external_ids?.isrc === 'string' ? t.external_ids.isrc : null,
    year: Number.isInteger(year) ? year : null,
    durationMs: typeof t.duration_ms === 'number' ? t.duration_ms : 0,
    popularity: typeof t.popularity === 'number' ? t.popularity : null,
    url: typeof t.external_urls?.spotify === 'string' ? t.external_urls.spotify : `https://open.spotify.com/track/${t.id}`,
  };
}

/** Accetta un id, un link open.spotify.com/track/… o un URI spotify:track:… */
export function trackId(value: string): string | null {
  const m = /(?:track[/:])([A-Za-z0-9]{22})/.exec(value) ?? /^([A-Za-z0-9]{22})$/.exec(value.trim());
  return m?.[1] ?? null;
}

const clean = (v: string | null) => (v ?? '').replace(/["\n\r]/g, ' ').trim().slice(0, 100);

export async function GET(request: Request): Promise<Response> {
  const url = new URL(request.url);
  const op = url.searchParams.get('op');

  if (op === 'status') {
    const configured = Boolean(process.env.SPOTIFY_CLIENT_ID && process.env.SPOTIFY_CLIENT_SECRET);
    let ok = false;
    if (configured) ok = await spotifyToken().then(() => true, () => false);
    return json({ configured, ok });
  }

  if (!(await isAdmin(request))) return json({ error: 'forbidden' }, 403);

  try {
    if (op === 'search') {
      const artist = clean(url.searchParams.get('artist'));
      const title = clean(url.searchParams.get('title'));
      if (!title) return json({ error: 'title' }, 400);
      const q = artist ? `track:"${title}" artist:"${artist}"` : title;
      const body = (await spotify(`/search?type=track&limit=10&market=${MARKET}&q=${encodeURIComponent(q)}`)) as {
        tracks?: { items?: unknown[] };
      } | null;
      let items = body?.tracks?.items ?? [];
      if (!items.length && artist) {
        // Ricerca più larga: titoli con apostrofi o sottotitoli sfuggono alla ricerca per campi.
        const loose = (await spotify(`/search?type=track&limit=10&market=${MARKET}&q=${encodeURIComponent(`${artist} ${title}`)}`)) as {
          tracks?: { items?: unknown[] };
        } | null;
        items = loose?.tracks?.items ?? [];
      }
      return json({ tracks: items.map(toTrack).filter((t): t is SpotifyTrack => t !== null) });
    }

    if (op === 'track') {
      const id = trackId(url.searchParams.get('id') ?? '');
      if (!id) return json({ error: 'id' }, 400);
      return json({ track: toTrack(await spotify(`/tracks/${id}?market=${MARKET}`)) });
    }
  } catch (err) {
    const message = err instanceof Error ? err.message : 'error';
    return json({ error: message }, message === 'rate' ? 429 : message === 'not-configured' ? 503 : 502);
  }

  return json({ error: 'op' }, 400);
}
