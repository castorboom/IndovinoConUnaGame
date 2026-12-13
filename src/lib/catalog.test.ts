import { describe, expect, it } from 'vitest';
import { parseTrack, sameSong } from './catalog';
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
