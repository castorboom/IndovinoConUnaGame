import { normalize } from '../lib/text';

export type Difficulty = 'facile' | 'media' | 'difficile';

/** Chiave del documento di un artista: "Max Gazzè" → "max-gazze". */
export function artistId(name: string): string {
  return normalize(name).replace(/ /g, '-');
}

export interface CsvRow {
  /** Riga nel file, contando dalla prima (intestazione compresa). */
  line: number;
  artist: string;
  title: string;
  year: number | undefined;
  difficulty: Difficulty | undefined;
  tags: string[];
  spotify: string | undefined;
}

/** A cosa può corrispondere una colonna del file. */
export type Field = 'artist' | 'title' | 'combined' | 'year' | 'difficulty' | 'tags' | 'spotify' | 'ignore';

export const FIELD_LABELS: Record<Field, string> = {
  artist: 'Artista',
  title: 'Titolo',
  combined: 'Artista – Titolo (insieme)',
  year: 'Anno',
  difficulty: 'Difficoltà',
  tags: 'Tag',
  spotify: 'Link Spotify',
  ignore: '— ignora —',
};

export interface Table {
  /** Intestazioni (o "Colonna 1, 2…" se il file non ne ha). */
  headers: string[];
  hasHeader: boolean;
  /** Righe di dati, senza l'intestazione. */
  rows: string[][];
}

/** Divide il testo in righe e celle: gestisce virgolette, "" e a capo dentro le celle. */
export function splitCsv(text: string, delimiter: string): string[][] {
  const out: string[][] = [];
  let row: string[] = [];
  let cell = '';
  let quoted = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (quoted) {
      if (c === '"' && text[i + 1] === '"') {
        cell += '"';
        i++;
      } else if (c === '"') quoted = false;
      else cell += c;
    } else if (c === '"' && cell === '') quoted = true;
    else if (c === delimiter) {
      row.push(cell);
      cell = '';
    } else if (c === '\n' || c === '\r') {
      if (c === '\r' && text[i + 1] === '\n') i++;
      row.push(cell);
      out.push(row);
      row = [];
      cell = '';
    } else cell += c;
  }
  if (cell !== '' || row.length) {
    row.push(cell);
    out.push(row);
  }
  return out.map((r) => r.map((c) => c.trim())).filter((r) => r.some((c) => c !== ''));
}

/** Tab (incollato da Excel/Sheets), punto e virgola (Excel italiano) o virgola. */
export function detectDelimiter(text: string): string {
  const sample = text.split(/\r?\n/).slice(0, 5).join('\n');
  const counts = ['\t', ';', ','].map((d) => [d, sample.split(d).length] as const);
  return [...counts].sort((a, b) => b[1] - a[1])[0]?.[0] ?? ';';
}

const ALIASES: Record<string, Field> = {
  artista: 'artist',
  artist: 'artist',
  artisti: 'artist',
  cantante: 'artist',
  interprete: 'artist',
  autore: 'artist',
  titolo: 'title',
  title: 'title',
  brano: 'title',
  canzone: 'title',
  song: 'title',
  track: 'title',
  artistatitolo: 'combined',
  brani: 'combined',
  anno: 'year',
  year: 'year',
  uscita: 'year',
  annouscita: 'year',
  difficolta: 'difficulty',
  difficulty: 'difficulty',
  livello: 'difficulty',
  tag: 'tags',
  tags: 'tags',
  etichette: 'tags',
  categoria: 'tags',
  genere: 'tags',
  spotify: 'spotify',
  link: 'spotify',
  url: 'spotify',
  linkspotify: 'spotify',
};

const headerField = (h: string): Field | undefined => ALIASES[normalize(h).replace(/ /g, '')];

export function parseTable(raw: string): Table {
  const text = raw.replace(/^\uFEFF/, '');
  const cells = splitCsv(text, detectDelimiter(text));
  const width = Math.max(0, ...cells.map((r) => r.length));
  const first = cells[0] ?? [];
  const hasHeader = first.some((h) => headerField(h) !== undefined);
  const headers = hasHeader
    ? Array.from({ length: width }, (_, i) => first[i] || `Colonna ${i + 1}`)
    : Array.from({ length: width }, (_, i) => `Colonna ${i + 1}`);
  return { headers, hasHeader, rows: hasHeader ? cells.slice(1) : cells };
}

export function parseDifficulty(value: string): Difficulty | undefined {
  const v = normalize(value);
  if (['facile', 'easy', '1', 'f'].includes(v)) return 'facile';
  if (['media', 'medio', 'medium', '2', 'm'].includes(v)) return 'media';
  if (['difficile', 'hard', '3', 'd'].includes(v)) return 'difficile';
  return undefined;
}

export function parseTags(value: string): string[] {
  return [...new Set(value.split(/[,|/]/).map((t) => t.trim().toLowerCase()).filter(Boolean))];
}

const parseYear = (value: string): number | undefined => {
  const m = /\b(19\d\d|20\d\d)\b/.exec(value);
  return m ? Number(m[1]) : undefined;
};

/** "Vasco Rossi - Albachiara" → ["Vasco Rossi", "Albachiara"]. */
export function splitCombined(value: string): [string, string] | null {
  const m = /^(.+?)\s+[-–—]\s+(.+)$/.exec(value.trim());
  return m?.[1] && m[2] ? [m[1].trim(), m[2].trim()] : null;
}

const isSpotify = (v: string) => /open\.spotify\.com\/(intl-[a-z]+\/)?track\/|^spotify:track:/i.test(v);

/**
 * Associa ogni colonna a un campo: prima dal nome dell'intestazione, poi dal
 * contenuto (anni, link Spotify, livelli di difficoltà, nomi di artisti già
 * in catalogo, "Artista – Titolo" in una cella).
 */
export function autoMap(table: Table, knownArtists: ReadonlySet<string> = new Set()): Field[] {
  const sample = table.rows.slice(0, 50);
  const column = (i: number) => sample.map((r) => r[i] ?? '').filter(Boolean);
  const share = (values: string[], test: (v: string) => boolean) => (values.length ? values.filter(test).length / values.length : 0);

  const fields: (Field | undefined)[] = table.headers.map((h) => (table.hasHeader ? headerField(h) : undefined));
  const taken = new Set(fields.filter((f): f is Field => f !== undefined && f !== 'ignore'));
  const assign = (i: number, f: Field) => {
    if (fields[i] !== undefined || (taken.has(f) && f !== 'ignore')) return;
    fields[i] = f;
    taken.add(f);
  };

  table.headers.forEach((_, i) => {
    const values = column(i);
    if (!values.length) return assign(i, 'ignore');
    if (share(values, isSpotify) >= 0.6) assign(i, 'spotify');
    else if (share(values, (v) => /^\s*(19|20)\d\d\s*$/.test(v)) >= 0.8) assign(i, 'year');
    else if (share(values, (v) => parseDifficulty(v) !== undefined) >= 0.8) assign(i, 'difficulty');
    else if (share(values, (v) => splitCombined(v) !== null) >= 0.7 && !taken.has('artist')) assign(i, 'combined');
    else if (knownArtists.size && share(values, (v) => knownArtists.has(normalize(v))) >= 0.5) assign(i, 'artist');
  });

  // Le colonne di testo rimaste: prima l'artista, poi il titolo, poi i tag.
  for (const f of ['artist', 'title', 'tags'] as const) {
    if (taken.has(f) || (taken.has('combined') && f !== 'tags')) continue;
    const i = fields.findIndex((x) => x === undefined);
    if (i >= 0) assign(i, f);
  }
  return fields.map((f) => f ?? 'ignore');
}

export interface MappingCheck {
  ok: boolean;
  problem?: string;
}

export function checkMapping(mapping: Field[]): MappingCheck {
  const count = (f: Field) => mapping.filter((x) => x === f).length;
  for (const f of ['artist', 'title', 'combined', 'year', 'difficulty', 'tags', 'spotify'] as const) {
    if (count(f) > 1) return { ok: false, problem: `Il campo «${FIELD_LABELS[f]}» è assegnato a più colonne.` };
  }
  const hasPair = count('artist') === 1 && count('title') === 1;
  if (!hasPair && count('combined') !== 1) {
    return { ok: false, problem: 'Servono le colonne Artista e Titolo, oppure una colonna «Artista – Titolo».' };
  }
  return { ok: true };
}

export interface BuildResult {
  rows: CsvRow[];
  errors: string[];
}

/** Trasforma la tabella in righe del catalogo secondo la mappatura scelta. */
export function buildRows(table: Table, mapping: Field[]): BuildResult {
  const errors: string[] = [];
  const rows: CsvRow[] = [];
  const offset = table.hasHeader ? 2 : 1;
  table.rows.forEach((cells, i) => {
    const line = i + offset;
    const get = (f: Field) => {
      const index = mapping.indexOf(f);
      return index < 0 ? '' : (cells[index] ?? '').trim();
    };
    let artist = get('artist');
    let title = get('title');
    if ((!artist || !title) && get('combined')) {
      const pair = splitCombined(get('combined'));
      if (pair) [artist, title] = pair;
    }
    if (!artist || !title) {
      errors.push(`Riga ${line}: artista o titolo mancante, saltata.`);
      return;
    }
    const yearText = get('year');
    const year = yearText ? parseYear(yearText) : undefined;
    if (yearText && !year) errors.push(`Riga ${line}: anno «${yearText}» ignorato.`);
    const diffText = get('difficulty');
    const difficulty = diffText ? parseDifficulty(diffText) : undefined;
    if (diffText && !difficulty) errors.push(`Riga ${line}: difficoltà «${diffText}» ignorata (facile, media, difficile).`);
    const spotify = get('spotify');
    rows.push({ line, artist, title, year, difficulty, tags: parseTags(get('tags')), spotify: spotify || undefined });
  });
  return { rows, errors };
}

/** Lettura completa con mappatura automatica (comoda per i test e per i file del modello). */
export function parseCatalogCsv(raw: string, knownArtists?: ReadonlySet<string>): BuildResult & { mapping: Field[] } {
  const table = parseTable(raw);
  const mapping = autoMap(table, knownArtists);
  const check = checkMapping(mapping);
  if (!check.ok) return { rows: [], errors: [check.problem ?? 'Colonne non riconosciute.'], mapping };
  return { ...buildRows(table, mapping), mapping };
}
