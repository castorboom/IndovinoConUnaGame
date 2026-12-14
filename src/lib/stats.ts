/**
 * Statistiche di gioco anonime e aggregate: solo contatori per brano, nessun
 * dato sul giocatore. Si scrivono con la REST API del Realtime Database
 * (incremento atomico lato server), così il gioco classico non carica l'SDK
 * Firebase. Le regole accettano solo "+1" su questi campi e solo per i brani
 * del catalogo pubblicato (catalogIds, scritto dal backoffice a ogni
 * pubblicazione); legge solo l'amministratore, dal backoffice.
 *
 *   cp  partite classiche giocate      cw  partite classiche vinte
 *   c0…c5  vittorie al 1°…6° tentativo
 *   pp  round Party giocati            pg  round Party in cui qualcuno ha indovinato
 */
export type StatField = 'cp' | 'cw' | 'c0' | 'c1' | 'c2' | 'c3' | 'c4' | 'c5' | 'pp' | 'pg';

export type TrackStats = Partial<Record<StatField, number>>;

const env = import.meta.env;
const DB_URL = (env.VITE_FIREBASE_DATABASE_URL as string | undefined)?.replace(/\/$/, '');
// In sviluppo e nei test (emulatori) non si sporcano le statistiche vere.
const ENABLED = Boolean(DB_URL) && env.PROD && !env.VITE_FIREBASE_EMULATOR;

/** Incrementa i contatori di un brano. Non lancia mai e non blocca il gioco. */
export function recordStats(trackId: number, fields: readonly StatField[]): void {
  if (!ENABLED || !Number.isSafeInteger(trackId) || trackId < 0 || !fields.length) return;
  const body = Object.fromEntries([...new Set(fields)].map((f) => [f, { '.sv': { increment: 1 } }]));
  void fetch(`${DB_URL}/stats/tracks/${trackId}.json`, {
    method: 'PATCH',
    body: JSON.stringify(body),
    keepalive: true,
    credentials: 'omit',
    referrerPolicy: 'no-referrer',
  }).catch(() => undefined);
}

/** Campi da incrementare per una partita classica finita. */
export function classicFields(wonAt: number): StatField[] {
  if (wonAt < 0 || wonAt > 5) return ['cp'];
  return ['cp', 'cw', `c${wonAt}` as StatField];
}

export type Suggested = 'facile' | 'media' | 'difficile';

export interface StatsSummary {
  plays: number;
  /** Quota indovinata, 0-1. */
  rate: number;
  /** Tentativo medio delle vittorie classiche (1-6), se ce ne sono. */
  avgAttempt: number | null;
  /** Difficoltà suggerita, solo con abbastanza partite. */
  suggested: Suggested | null;
}

export const MIN_PLAYS_FOR_SUGGESTION = 10;

export function summarize(s: TrackStats | undefined): StatsSummary | null {
  if (!s) return null;
  const plays = (s.cp ?? 0) + (s.pp ?? 0);
  if (!plays) return null;
  const wins = (s.cw ?? 0) + (s.pg ?? 0);
  const rate = wins / plays;
  let weighted = 0;
  let count = 0;
  for (let i = 0; i < 6; i++) {
    const n = s[`c${i}` as StatField] ?? 0;
    weighted += n * (i + 1);
    count += n;
  }
  const suggested = plays < MIN_PLAYS_FOR_SUGGESTION ? null : rate >= 0.7 ? 'facile' : rate >= 0.4 ? 'media' : 'difficile';
  return { plays, rate, avgAttempt: count ? weighted / count : null, suggested };
}
