import { describe, expect, it } from 'vitest';
import { languageOf } from './language';

const song = (title: string, artist = 'Nessuno', tags?: string[]) => ({ title, artist, ...(tags ? { tags } : {}) });
const alone = (title: string, artist?: string, tags?: string[]) => languageOf([song(title, artist, tags)])(song(title, artist, tags));

describe('languageOf', () => {
  it('riconosce i titoli italiani, anche con parole ambigue', () => {
    for (const t of ['In bicicletta', 'A muso duro', 'Indietro no', 'Le ragazze', 'Su quel pianeta libero', 'La canzone di Gaston', 'Perché no'])
      expect([t, alone(t)]).toEqual([t, 'it']);
  });

  it('riconosce i titoli stranieri', () => {
    for (const t of ['Like a Virgin', 'The Music I Like', 'All the Things She Said', 'Cuando calienta el sol', 'Je ne regrette rien'])
      expect([t, alone(t)]).toEqual([t, 'other']);
  });

  it('il titolo conta più dell’artista', () => {
    expect(alone('Never Be the Same', 'Alexia', ['italiani'])).toBe('other');
  });

  it('se il titolo non dice nulla valgono i tag, poi gli altri brani dell’artista', () => {
    expect(alone('Maometto', 'X', ['cantautori'])).toBe('it');
    expect(alone('Umbrella', 'Rihanna', ['internazionale'])).toBe('other');
    const list = [song('Roma Roma', 'Band'), song('You and the night', 'Band'), song('Into the fire', 'Band')];
    expect(languageOf(list)(list[0]!)).toBe('other');
  });
});
