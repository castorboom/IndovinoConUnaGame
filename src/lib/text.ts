/** Minuscole, senza accenti né punteggiatura: "Max Gazzè" → "max gazze". */
export function normalize(value: string): string {
  return value
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .toLowerCase()
    .replace(/&/g, ' e ')
    .replace(/[^a-z0-9]+/g, ' ')
    .trim();
}

/** Titolo senza suffissi tipo "(Remastered)", "[Live]", " - Radio Edit". */
export function baseTitle(title: string): string {
  const cut = title
    .replace(/\s*[([].*$/, '')
    .replace(/\s+-\s+.*$/, '')
    .trim();
  return cut || title.trim();
}

/** Primo artista di una collaborazione: "Elisa & Tizio" → "Elisa". */
export function primaryArtist(artist: string): string {
  const first = artist.split(/\s*(?:,|&|\bfeat\.?|\bft\.?|\bcon\b|\bwith\b)\s*/i)[0];
  return (first ?? artist).trim() || artist.trim();
}

const ALTERNATE =
  /\b(rmx|remix|mix|unplugged|reprise|remaster(?:ed)?|live|version|versione|edit|concert|concerto|studio|registrazione|dal vivo|strumentale|instrumental|karaoke|acoustic|acustica|demo)\b/i;

/** Versioni alternative (live, remix, …) che renderebbero ambigua la risposta. */
export function isAlternateVersion(title: string): boolean {
  return ALTERNATE.test(title);
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null && !Array.isArray(value);
}
