import { describe, expect, it } from 'vitest';
import { classicFields, summarize } from './stats';

describe('statistiche anonime', () => {
  it('sceglie i contatori di una partita classica', () => {
    expect(classicFields(-1)).toEqual(['cp']);
    expect(classicFields(2)).toEqual(['cp', 'cw', 'c2']);
  });

  it('riassume e suggerisce la difficoltà solo con abbastanza partite', () => {
    expect(summarize(undefined)).toBeNull();
    expect(summarize({ cp: 4, cw: 4, c0: 4 })).toMatchObject({ plays: 4, rate: 1, avgAttempt: 1, suggested: null });
    expect(summarize({ cp: 10, cw: 8, c0: 4, c3: 4, pp: 10, pg: 2 })).toMatchObject({ plays: 20, rate: 0.5, avgAttempt: 2.5, suggested: 'media' });
    expect(summarize({ pp: 12, pg: 11 })?.suggested).toBe('facile');
    expect(summarize({ cp: 15, cw: 3, c5: 3 })?.suggested).toBe('difficile');
  });
});
