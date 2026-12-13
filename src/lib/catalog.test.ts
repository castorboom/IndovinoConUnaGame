import { afterEach, describe, expect, it, vi } from 'vitest';
import { parseTrack, pickFromCatalog, sameSong, searchPublished, searchTracks } from './catalog';
import { seeded, shuffle } from './rng';
import { baseTitle, isAlternateVersion, normalize, primaryArtist } from './text';

const raw = {
  kind: 'song',
  trackId: 1,
  trackName: 'Luce (Tramonti a nord est)',
  artistName: 'Elisa',
  previewUrl: 'https://audio-ssl.itunes.apple.com/itunes-assets/a.m4a',
  artworkUrl100: 'https://is1-ssl.mzstatic.com/image/thumb/x/100x100bb.jpg',
  trackViewUrl: 'https://music.apple.com/it/album/luce/1?i=1',
};

describe('text', () => {
  it('normalizza accenti e punteggiatura', () => {
    expect(normalize('Max Gazzè')).toBe('max gazze');
    expect(normalize('Coma_Cose')).toBe('coma cose');
    expect(normalize('Al Bano & Romina Power')).toBe('al bano e romina power');
  });
  it('estrae titolo base e artista principale', () => {
    expect(baseTitle('Luce (Tramonti a nord est)')).toBe('Luce');
    expect(baseTitle('Albachiara - Remastered 2017')).toBe('Albachiara');
    expect(baseTitle('(Se) Fosse')).toBe('(Se) Fosse');
    expect(primaryArtist('Elisa & Matilda De Angelis')).toBe('Elisa');
    expect(primaryArtist('Zucchero feat. Sting')).toBe('Zucchero');
  });
  it('riconosce le versioni alternative', () => {
    expect(isAlternateVersion('Sally (Live)')).toBe(true);
    expect(isAlternateVersion('Vivere - Remastered')).toBe(true);
    expect(isAlternateVersion('Vivere')).toBe(false);
    expect(isAlternateVersion('Olivetti')).toBe(false);
  });
});

describe('parseTrack', () => {
  it('accetta un brano valido e ingrandisce la copertina', () => {
    expect(parseTrack(raw)).toMatchObject({ id: 1, artist: 'Elisa', artwork: 'https://is1-ssl.mzstatic.com/image/thumb/x/600x600bb.jpg' });
  });
  it('scarta URL non https o di host inattesi', () => {
    expect(parseTrack({ ...raw, previewUrl: 'http://audio-ssl.itunes.apple.com/a.m4a' })).toBeNull();
    expect(parseTrack({ ...raw, previewUrl: 'https://evil.example/a.m4a' })).toBeNull();
    expect(parseTrack({ ...raw, previewUrl: 'https://apple.com.evil.example/a.m4a' })).toBeNull();
    expect(parseTrack({ ...raw, previewUrl: 'javascript:alert(1)' })).toBeNull();
    expect(parseTrack({ ...raw, artworkUrl100: 'https://evil.example/x.jpg' })?.artwork).toBe('');
    expect(parseTrack({ ...raw, trackViewUrl: 'javascript:alert(1)' })?.url).toBe('');
  });
  it('scarta risultati malformati', () => {
    expect(parseTrack(null)).toBeNull();
    expect(parseTrack({ ...raw, kind: 'music-video' })).toBeNull();
    expect(parseTrack({ ...raw, trackId: '1' })).toBeNull();
  });
});

describe('sameSong', () => {
  it('considera uguali edizioni diverse dello stesso brano', () => {
    const a = { id: 1, artist: 'Vasco Rossi', title: 'Albachiara' };
    expect(sameSong(a, { id: 2, artist: 'Vasco Rossi', title: 'Albachiara (Remastered 2017)' })).toBe(true);
    expect(sameSong(a, { id: 3, artist: 'Vasco Rossi', title: 'Sally' })).toBe(false);
    expect(sameSong(a, { id: 4, artist: 'Elisa', title: 'Albachiara' })).toBe(false);
  });
});

describe('rng', () => {
  it('è deterministico a parità di seme', () => {
    const items = [1, 2, 3, 4, 5, 6, 7, 8];
    expect(shuffle(items, seeded('20261213'))).toEqual(shuffle(items, seeded('20261213')));
    expect(shuffle(items, seeded('20261213'))).not.toEqual(shuffle(items, seeded('20261214')));
    expect([...shuffle(items, seeded('x'))].sort()).toEqual(items);
  });
});

describe('searchTracks', () => {
  afterEach(() => vi.unstubAllGlobals());

  it('mostra una sola riga per canzone anche se è in più album o versioni', async () => {
    const song = (trackId: number, trackName: string, artistName = 'Vasco Rossi') => ({ ...raw, trackId, trackName, artistName });
    const results = [
      song(1, 'Albachiara'),
      song(2, 'Albachiara'), // altro album
      song(3, 'Albachiara (Remastered 2017)'),
      song(4, 'Albachiara - Live'),
      song(5, 'Sally (Live)'), // esiste solo la versione live: deve restare selezionabile
      song(6, 'Albachiara', 'Artista Fuori Elenco'),
    ];
    vi.stubGlobal('fetch', vi.fn(async () => new Response(JSON.stringify({ results }))));
    const found = await searchTracks('albachiara');
    expect(found.map((t) => `${t.artist} – ${t.title}`)).toEqual(['Vasco Rossi – Albachiara', 'Vasco Rossi – Sally']);
    // Qualunque edizione sia la canzone da indovinare, la riga scelta è giusta.
    for (const edition of results.slice(0, 4)) {
      expect(sameSong(found[0]!, { id: edition.trackId, artist: edition.artistName, title: edition.trackName })).toBe(true);
    }
  });
});

describe('catalogo pubblicato', () => {
  const t = (id: number, title: string, artist: string, artistId: string, rank: number) => ({
    id,
    title,
    artist,
    artistId,
    rank,
    previewUrl: 'https://audio-ssl.itunes.apple.com/a.m4a',
    artwork: '',
    url: '',
  });
  const catalog = {
    version: 1,
    daily: {},
    artists: [
      { id: 'vasco-rossi', name: 'Vasco Rossi' },
      { id: 'elisa', name: 'Elisa' },
    ],
    tracks: [
      t(1, 'Albachiara', 'Vasco Rossi', 'vasco-rossi', 0),
      t(2, 'Albachiara (Live)', 'Vasco Rossi', 'vasco-rossi', 1),
      t(3, 'Vita spericolata', 'Vasco Rossi', 'vasco-rossi', 2),
      t(4, 'Luce (Tramonti a nord est)', 'Elisa', 'elisa', 0),
    ],
  };

  it('cerca per parole in titolo e artista, una riga per canzone', () => {
    expect(searchPublished(catalog, 'alba').map((x) => x.title)).toEqual(['Albachiara']);
    expect(searchPublished(catalog, 'vasco vita').map((x) => x.title)).toEqual(['Vita spericolata']);
    expect(searchPublished(catalog, 'luce elisa').map((x) => x.title)).toEqual(['Luce']);
  });

  it('sceglie la stessa canzone con lo stesso seme, qualunque sia l’ordine di pubblicazione', () => {
    const reversed = { ...catalog, artists: [...catalog.artists].reverse(), tracks: [...catalog.tracks].reverse() };
    for (const seed of ['20261213', '20261214', '20270101']) {
      expect(pickFromCatalog(reversed, seed)?.id).toBe(pickFromCatalog(catalog, seed)?.id);
    }
  });
});
