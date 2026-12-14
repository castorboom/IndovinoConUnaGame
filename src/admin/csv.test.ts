import { describe, expect, it } from 'vitest';
import { autoMap, buildRows, checkMapping, parseCatalogCsv, parseTable, splitCsv } from './csv';

describe('CSV del catalogo', () => {
  it('gestisce virgolette, separatori dentro le celle e righe vuote', () => {
    expect(splitCsv('a;"b;c";"d ""e"""\r\n\r\n1;2;3', ';')).toEqual([
      ['a', 'b;c', 'd "e"'],
      ['1', '2', '3'],
    ]);
  });

  it('legge il modello con intestazione italiana e BOM di Excel', () => {
    const csv = '﻿Artista;Titolo;Anno;Difficoltà;Tag;Spotify\nVasco Rossi;Albachiara;1979;Facile;Anni 70, rock;\n';
    const { rows, errors } = parseCatalogCsv(csv);
    expect(errors).toEqual([]);
    expect(rows).toEqual([
      { line: 2, artist: 'Vasco Rossi', title: 'Albachiara', year: 1979, difficulty: 'facile', tags: ['anni 70', 'rock'], spotify: undefined },
    ]);
  });

  it('riconosce virgola e intestazioni inglesi, e segnala i valori non validi', () => {
    const { rows, errors } = parseCatalogCsv('artist,title,year,difficulty\nElisa,Luce,duemila,boh\n,Senza artista\n');
    expect(rows).toHaveLength(1);
    expect(rows[0]).toMatchObject({ artist: 'Elisa', title: 'Luce', year: undefined, difficulty: undefined });
    expect(errors).toHaveLength(3);
  });

  it('riconosce le colonne dal contenuto quando manca l’intestazione (incollato da Excel)', () => {
    const pasted = ['Albachiara\tVasco Rossi\t1979\thttps://open.spotify.com/track/abc', 'Caruso\tLucio Dalla\t1986\thttps://open.spotify.com/track/def'].join('\n');
    const table = parseTable(pasted);
    expect(table.hasHeader).toBe(false);
    const mapping = autoMap(table, new Set(['vasco rossi', 'lucio dalla']));
    expect(mapping).toEqual(['title', 'artist', 'year', 'spotify']);
    expect(buildRows(table, mapping).rows[1]).toMatchObject({ line: 2, artist: 'Lucio Dalla', title: 'Caruso', year: 1986 });
  });

  it('divide una colonna «Artista – Titolo»', () => {
    const { rows, mapping } = parseCatalogCsv('Vasco Rossi - Albachiara\nMia Martini – Almeno tu nell\'universo\n');
    expect(mapping).toEqual(['combined']);
    expect(rows.map((r) => `${r.artist}|${r.title}`)).toEqual(['Vasco Rossi|Albachiara', "Mia Martini|Almeno tu nell'universo"]);
  });

  it('segnala una mappatura incompleta o doppia', () => {
    expect(checkMapping(['artist', 'year']).ok).toBe(false);
    expect(checkMapping(['artist', 'title', 'title']).ok).toBe(false);
    expect(checkMapping(['combined', 'tags']).ok).toBe(true);
  });
});
