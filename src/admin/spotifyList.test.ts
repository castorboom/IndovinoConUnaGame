import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { isEditorialId, playlistId, toPlaylistPage } from '../../api/spotify';
import { searchItunes } from '../lib/catalog';
import { applyPlan, originalYear, planImport, spotifyRows } from './importCsv';
import { loadSpotifyList, parseSpotifyLinks, type SpotifyTrack } from './spotify';
import type { AdminArtist, AdminTrack } from './store';
import { artistHints, decadeFromName, decadeTag, genreTag, listHints, listNameTag, planHints, withTags } from './tagHints';

vi.mock('../party/firebase', () => ({ auth: { currentUser: { getIdToken: async () => 'token' } }, db: null, firebaseApp: null }));
vi.mock('../lib/catalog', async (original) => ({ ...(await original<typeof import('../lib/catalog')>()), searchItunes: vi.fn() }));

const P = '37i9dQZF1DXcBWIGoYBM5M';
const T1 = '4iV5W9uYEdYUVa79Axb7Rh';
const T2 = '1301WleyT98MSxVHPZCA6M';

const sp = (over: Partial<SpotifyTrack> = {}): SpotifyTrack => ({
  id: T1,
  name: 'Albachiara - Remastered 2019',
  artists: ['Vasco Rossi'],
  isrc: 'IT0000000001',
  year: 2019,
  durationMs: 245_000,
  popularity: null,
  url: '',
  ...over,
});
const known = (id: number, title: string, tags: string[]): AdminTrack => ({
  id, title, artist: 'Vasco Rossi', previewUrl: '', artwork: '', url: '', status: 'approved', tags, themes: [],
});

describe('playlist Spotify: server', () => {
  it('riconosce link, URI e id', () => {
    expect(playlistId(`https://open.spotify.com/intl-it/playlist/${P}?si=abc`)).toBe(P);
    expect(playlistId(`spotify:playlist:${P}`)).toBe(P);
    expect(playlistId('https://example.com')).toBeNull();
    expect([P, T1].map(isEditorialId)).toEqual([true, false]);
  });

  it('salta podcast, file locali e brani rimossi, e indica la pagina successiva', () => {
    const song = { type: 'track', id: T1, name: 'Sally', artists: [{ name: 'Vasco Rossi' }], album: { release_date: '1996' } };
    const items = [{ item: song }, { item: { ...song, type: 'episode' } }, { item: song, is_local: true }, { item: null }];
    const page = toPlaylistPage({ items, total: 104 }, 100);
    expect(page).toMatchObject({ skipped: 3, total: 104, next: null });
    expect(page.tracks).toHaveLength(1);
    expect(toPlaylistPage({ items, total: 10 }, 0).next).toBe(4);
    expect(toPlaylistPage({ items: [], total: 10 }, 4).next).toBeNull(); // mai un ciclo infinito
  });
});

describe('playlist Spotify: lettura', () => {
  const reply = (body: unknown, status = 200) => new Response(JSON.stringify(body), { status });
  afterEach(() => vi.unstubAllGlobals());

  it('distingue playlist e brani incollati', () => {
    expect(parseSpotifyLinks(`https://open.spotify.com/track/${T1}\nhttps://open.spotify.com/track/${T2}\nspotify:track:${T1}`)).toEqual({
      playlists: [],
      tracks: [T1, T2],
    });
  });

  it('scorre tutte le pagine', async () => {
    const pages = [
      reply({ playlist: { name: 'Estate', owner: 'Io' } }),
      reply({ tracks: [sp()], skipped: 1, total: 3, next: 2 }),
      reply({ tracks: [sp({ id: T2 })], skipped: 0, total: 3, next: null }),
    ];
    vi.stubGlobal('fetch', vi.fn(async () => pages.shift()));
    const list = await loadSpotifyList(`https://open.spotify.com/playlist/${P}`, () => undefined);
    expect(list).toMatchObject({ name: 'Estate', owner: 'Io', skipped: 1 });
    expect(list.tracks.map((t) => t.id)).toEqual([T1, T2]);
  });

  it('spiega perché una playlist editoriale non si legge', async () => {
    vi.stubGlobal('fetch', vi.fn(async () => reply({ error: 'editorial' }, 404)));
    await expect(loadSpotifyList(`spotify:playlist:${P}`, () => undefined)).rejects.toThrow(/incolla qui i link/);
  });
});

describe('ricognizione dei tag', () => {
  it('ricava il decennio da anno e nome', () => {
    expect([1984, 2003, 2015, undefined].map(decadeTag)).toEqual(['anni 80', 'anni 2000', 'anni 2010', null]);
    expect(["Il meglio degli anni '80", 'Hits 90s', 'Anni 2000', 'Top 50 Italia', 'Anni 80 e anni 90'].map(decadeFromName)).toEqual([
      'anni 80', 'anni 90', 'anni 2000', null, null,
    ]);
  });

  it('riconosce i temi nel nome e i tag già in catalogo, a parola intera', () => {
    expect(listHints('Tormentoni estivi & Falò', ['falò', 'torme', 'anni 80'])).toEqual(['estate', 'falò']);
  });

  it('traduce i generi e pulisce il nome della playlist', () => {
    expect(['Hip-Hop/Rap', 'Singer/Songwriter', 'Rock', 'Worldwide', undefined].map(genreTag)).toEqual(['rap', 'cantautori', 'rock', null, null]);
    expect(listNameTag('☀️ Estate, Mare | 2024')).toBe('estate mare 2024');
  });

  it('propone i tag ricorrenti di un artista, non quelli occasionali', () => {
    const tracks = [known(1, 'A', ['rock', 'anni 80']), known(2, 'B', ['rock', 'anni 80']), known(3, 'C', ['rock', 'anni 80', 'sanremo'])];
    expect(artistHints({ id: 'vasco-rossi', name: 'Vasco Rossi', enabled: true, tracks, updatedAt: 1 })).toEqual(['rock']);
  });

  it('usa l’anno più vecchio fra Spotify e iTunes', () => {
    expect(originalYear(2019, 1979)).toBe(1979);
    expect(originalYear(null, undefined)).toBeUndefined();
  });
});

describe('dalla playlist al catalogo', () => {
  beforeEach(() => {
    vi.mocked(searchItunes).mockResolvedValue([
      { id: 9, title: 'Albachiara', artist: 'Vasco Rossi', previewUrl: 'https://x.apple.com/a', artwork: '', url: '', durationMs: 245_500, genre: 'Rock', releaseYear: 1979 },
    ]);
  });

  it('crea il brano da rivedere con i tag confermati e senza campi di servizio', async () => {
    const artists: AdminArtist[] = [];
    const plan = await planImport(spotifyRows([sp()]), artists, 'insert', 'bar italia', () => undefined, () => false);
    const hints = planHints(plan, artists, 'Bar Italia');
    expect(hints).toEqual([[{ tag: 'anni 70', source: 'decade' }, { tag: 'rock', source: 'genre' }]]);
    const saved = applyPlan(plan.map((a) => withTags(a, ['anni 70'])), artists)[0]?.tracks[0];
    expect(saved).toMatchObject({ status: 'pending', match: 'exact', year: 1979, spotifyId: T1, tags: ['bar italia', 'anni 70'] });
    expect(saved).not.toHaveProperty('genre');
    expect(saved).not.toHaveProperty('releaseYear');
  });

  it('propone tag per i brani esistenti solo in UPSERT', async () => {
    const artists: AdminArtist[] = [{ id: 'vasco-rossi', name: 'Vasco Rossi', enabled: true, updatedAt: 1, tracks: [{ ...known(1, 'Albachiara', []), year: 1979 }] }];
    const run = async (mode: 'insert' | 'upsert') =>
      planHints(await planImport(spotifyRows([sp()]), artists, mode, '', () => undefined, () => false), artists, '');
    expect(await run('insert')).toEqual([[]]);
    expect(await run('upsert')).toEqual([[{ tag: 'anni 70', source: 'decade' }]]);
  });
});
