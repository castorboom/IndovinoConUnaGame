import { describe, expect, it } from 'vitest';
import type { CsvRow } from './csv';
import { applyPlan, bestMatch, type PlanAction } from './importCsv';
import type { AdminArtist, AdminTrack } from './store';

const track = (id: number, title: string, artist = 'Vasco Rossi') => ({ id, title, artist, previewUrl: 'https://x.mzstatic.com/a.m4a', artwork: '', url: '' });
const row = (artist: string, title: string): CsvRow => ({ line: 2, artist, title, year: undefined, difficulty: undefined, tags: [], spotify: undefined });

describe('abbinamento con iTunes', () => {
  it('preferisce la versione originale con stesso artista e titolo', () => {
    const results = [track(1, 'Albachiara (Live)'), track(2, 'Albachiara - Remastered'), track(3, 'Albachiara', 'Altro Artista')];
    expect(bestMatch(row('Vasco Rossi', 'Albachiara'), results)).toEqual({ track: results[1], match: 'exact' });
  });
  it('segnala come incerto un titolo solo simile', () => {
    expect(bestMatch(row('Vasco Rossi', 'Vita spericolata'), [track(4, 'Vita spericolata (Sanremo 1983)')])?.match).toBe('exact');
    expect(bestMatch(row('Vasco Rossi', 'Spericolata'), [track(4, 'Vita spericolata')])?.match).toBe('uncertain');
    expect(bestMatch(row('Vasco Rossi', 'Sally'), [track(5, 'Albachiara')])).toBeNull();
  });
});

describe('applicazione del piano', () => {
  const existing: AdminTrack = { ...track(1, 'Albachiara'), status: 'approved', tags: ['rock'], themes: [] };
  const artists: AdminArtist[] = [{ id: 'vasco-rossi', name: 'Vasco Rossi', enabled: true, tracks: [existing], updatedAt: 1 }];

  it('aggiunge i nuovi (anche creando l’artista) e aggiorna solo gli artisti toccati', () => {
    const plan: PlanAction[] = [
      { kind: 'theme-only', row: row('Vasco Rossi', 'Albachiara'), artistId: 'vasco-rossi', trackId: 1, after: { ...existing, themes: ['Estate'] } },
      { kind: 'insert', row: row('Elisa', 'Luce'), artistId: 'elisa', artistName: 'Elisa', track: { ...track(9, 'Luce', 'Elisa'), status: 'pending', tags: [], themes: ['Estate'] } },
      { kind: 'not-found', row: row('X', 'Y'), reason: '' },
    ];
    const changed = applyPlan(plan, artists);
    expect(changed.map((a) => a.id).sort()).toEqual(['elisa', 'vasco-rossi']);
    expect(changed.find((a) => a.id === 'vasco-rossi')?.tracks[0]?.themes).toEqual(['Estate']);
    expect(changed.find((a) => a.id === 'elisa')?.tracks[0]?.status).toBe('pending');
    expect(artists[0]?.tracks[0]?.themes).toEqual([]); // l'originale non cambia
  });
});
