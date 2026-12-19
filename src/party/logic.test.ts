import { describe, expect, it } from 'vitest';
import type { Track } from '../lib/catalog';
import { seeded } from '../lib/rng';
import { buildRounds, cleanCode, cleanName, makeCode, parseState, points, ranking, safeArtwork, scoreRound } from './logic';

const track = (id: number, artist: string, title: string): Track => ({
  id,
  artist,
  title,
  previewUrl: `https://audio-ssl.itunes.apple.com/${id}.m4a`,
  artwork: '',
  url: '',
});
const pool = (artist: string, base: number) => Array.from({ length: 6 }, (_, i) => track(base + i, artist, `${artist} canzone ${i}`));

describe('codici e nomi', () => {
  it('genera codici compatibili con le regole del database', () => {
    for (let i = 0; i < 200; i++) expect(makeCode()).toMatch(/^[A-HJ-NP-Z2-9]{4}$/);
  });
  it('ripulisce il codice digitato', () => {
    expect(cleanCode(' ab-0c1d2e ')).toBe('ABCD');
  });
  it('ripulisce i nomi', () => {
    expect(cleanName('  Lo​ris \n  il   Grande Indovino ')).toBe('Lo ris il Grande');
    expect(cleanName('‮')).toBe('');
  });
});

describe('punteggi', () => {
  it('premia la velocità', () => {
    expect(points(0, 1)).toBe(1000);
    expect(points(15_000, 1)).toBe(550);
    expect(points(30_000, 1)).toBe(100);
    expect(points(99_000, 1)).toBe(100);
    expect(points(-500, 1)).toBe(1000);
    expect(points(0, 3)).toBe(1100);
    expect(points(0, 99)).toBe(1200);
  });
  it('calcola il round e azzera la serie di chi sbaglia', () => {
    const prev = { a: { score: 500, delta: 500, correct: true, streak: 1 }, b: { score: 900, delta: 900, correct: true, streak: 2 } };
    const next = scoreRound(prev, ['a', 'b', 'c'], { a: { choice: 2, at: 1000 }, b: { choice: 1, at: 1000 } }, 2, 1000);
    expect(next.a).toEqual({ score: 1550, delta: 1050, correct: true, streak: 2 });
    expect(next.b).toEqual({ score: 900, delta: 0, correct: false, streak: 0 });
    expect(next.c).toEqual({ score: 0, delta: 0, correct: false, streak: 0 });
  });
  it('ordina la classifica gestendo i pari merito', () => {
    const players = {
      a: { name: 'A', avatar: '🎤', joinedAt: 1 },
      b: { name: 'B', avatar: '🎤', joinedAt: 2 },
      c: { name: 'C', avatar: '🎤', joinedAt: 3 },
    };
    const s = (score: number) => ({ score, delta: 0, correct: false, streak: 0 });
    const rows = ranking(players, { a: s(100), b: s(300), c: s(300) });
    expect(rows.map((r) => [r.uid, r.position])).toEqual([['b', 1], ['c', 1], ['a', 3]]);
  });
});

describe('buildRounds', () => {
  const pools = [pool('Elisa', 0), pool('Nek', 100), pool('Giorgia', 200), pool('Arisa', 300)];
  it('le alternative sono nella lingua della canzone, finché bastano', () => {
    const italian = ['Il cielo', 'La notte di San Lorenzo', 'Amore mio', 'Una strada', 'Vorrei', 'Le parole'].map((t, i) => track(i + 1, `Italiano ${i}`, t));
    const foreign = ['The Night', 'Like You Do', 'Into the Fire', 'What a World', 'My Heart'].map((t, i) => track(i + 50, `Straniero ${i}`, t));
    const titles = new Set(foreign.map((t) => t.title));
    const isForeign = (label: string) => [...titles].some((t) => label.endsWith(t));
    for (const r of buildRounds([...italian, ...foreign].map((t) => [t]), 11, seeded('lingua'))) {
      const kinds = new Set(r.options.map(isForeign));
      expect(kinds.size).toBe(1);
    }
    // Una sola straniera: si completa con quello che c'è.
    const [round] = buildRounds([[foreign[0]!]], 1, seeded('poche'), italian);
    expect(round?.options).toHaveLength(4);
  });

  it('crea round con quattro opzioni distinte e senza ripetere brani', () => {
    const rounds = buildRounds(pools, 10, seeded('test'));
    expect(rounds).toHaveLength(10);
    expect(new Set(rounds.map((r) => r.track.id)).size).toBe(10);
    for (const r of rounds) {
      expect(new Set(r.options).size).toBe(4);
      expect(r.options[r.correct]).toBe(`${r.track.artist} – ${r.track.title}`);
    }
  });
  it('usa come alternative gli altri titoli dello stesso artista, se ce ne sono abbastanza', () => {
    for (const r of buildRounds(pools, 10, seeded('stesso-artista'))) {
      for (const o of r.options) expect(o.startsWith(`${r.track.artist} –`)).toBe(true);
    }
  });
  it('prende i titoli dello stesso artista anche fuori dai brani in gioco', () => {
    const theme = [[track(1, 'Vasco Rossi', 'Albachiara')]];
    const extra = [
      track(2, 'Vasco Rossi', 'Sally'),
      track(3, 'Vasco Rossi', 'Vita spericolata'),
      track(4, 'Vasco Rossi', 'Senza parole'),
      track(5, 'Ligabue', 'Certe notti'),
      track(6, 'Nek', 'Laura non c’è'),
    ];
    for (let i = 0; i < 20; i++) {
      const [round] = buildRounds(theme, 1, Math.random, extra);
      expect(round?.options.every((o) => o.startsWith('Vasco Rossi –'))).toBe(true);
    }
  });
  it('se l’artista ha pochi titoli completa con altri artisti', () => {
    const [round] = buildRounds([[track(1, 'Elisa', 'Luce'), track(2, 'Elisa', 'Gli ostacoli del cuore')]], 1, seeded('pochi'), [
      track(3, 'Nek', 'Laura non c’è'),
      track(4, 'Arisa', 'Sincerità'),
    ]);
    expect(round?.options.filter((o) => o.startsWith('Elisa –'))).toHaveLength(2);
  });
  it('fallisce se non ci sono abbastanza brani', () => {
    expect(() => buildRounds([[track(1, 'A', 'x')]], 5)).toThrow();
  });
});

describe('validazione dei dati remoti', () => {
  it('accetta solo copertine https su mzstatic', () => {
    expect(safeArtwork('https://is1-ssl.mzstatic.com/a.jpg')).toBe('https://is1-ssl.mzstatic.com/a.jpg');
    expect(safeArtwork('https://evil.example/mzstatic.com/a.jpg')).toBeUndefined();
    expect(safeArtwork('javascript:alert(1)')).toBeUndefined();
  });
  it('scarta stati malformati', () => {
    expect(parseState({ phase: 'boh', round: 0, total: 1 })).toBeNull();
    expect(parseState(null)).toBeNull();
    const ok = parseState({ phase: 'question', round: 0, total: 5, roundId: 'r0', options: ['a', 'b', 'c', 'd'], startedAt: 1 });
    expect(ok?.options).toEqual(['a', 'b', 'c', 'd']);
    expect(parseState({ phase: 'question', round: 0, total: 5, options: ['a', 1] })?.options).toBeUndefined();
  });
});

describe('modalità in presenza e Schermo', () => {
  it('assegna più punti a chi indovina prima', async () => {
    const { stepPoints, stepSeconds } = await import('./logic');
    expect([0, 1, 5].map(stepSeconds)).toEqual([1, 2, 30]);
    expect([0, 1, 5, 99].map(stepPoints)).toEqual([6, 5, 1, 1]);
  });
  it('valida le istantanee ricevute dallo Schermo', async () => {
    const { parseSnapshot } = await import('./logic');
    const base = { mode: 'offline', phase: 'question', round: 0, total: 5, players: [], screenAudio: true };
    expect(parseSnapshot(JSON.stringify(base))).toMatchObject({ mode: 'offline', phase: 'question', screenAudio: true });
    expect(parseSnapshot('non json')).toBeNull();
    expect(parseSnapshot({ ...base, mode: 'altro' })).toBeNull();
    expect(parseSnapshot('x'.repeat(20000))).toBeNull();
    const audio = { id: 'a', limit: 99, playing: true };
    expect(parseSnapshot({ ...base, audio: { ...audio, src: 'https://evil.example/a.mp3' } })?.audio).toBeUndefined();
    expect(parseSnapshot({ ...base, audio: { ...audio, src: 'https://audio-ssl.itunes.apple.com/a.m4a' } })?.audio).toMatchObject({ limit: 30 });
    expect(parseSnapshot({ ...base, code: 'abcd' })?.code).toBeUndefined();
    expect(parseSnapshot({ ...base, code: 'ABCD' })?.code).toBe('ABCD');
    expect(parseSnapshot({ ...base, players: [{ id: 'p', name: 'x'.repeat(40) }, null] })?.players).toEqual([]);
  });
});

describe('alternative dello stesso periodo', () => {
  const song = (id: number, artist: string, year: number) => ({
    id,
    title: `Brano ${id}`,
    artist,
    year,
    previewUrl: 'https://a.mzstatic.com/x.m4a',
    artwork: '',
    url: '',
  });

  it('con l’anno noto preferisce alternative di ±5 anni, anche dal catalogo esteso', () => {
    const theme = [[song(1, 'A', 1985)]];
    const extra = [song(2, 'B', 1984), song(3, 'C', 1987), song(4, 'D', 1989), song(5, 'E', 2015), song(6, 'F', 2020)];
    for (let i = 0; i < 20; i++) {
      const [round] = buildRounds(theme, 1, Math.random, extra);
      expect(round?.track.id).toBe(1);
      expect(round?.options.some((o) => o.includes('Brano 5') || o.includes('Brano 6'))).toBe(false);
    }
  });
});
