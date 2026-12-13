import { randomSeed } from '../lib/rng';
import { readJSON, writeJSON } from '../lib/storage';
import { isRecord } from '../lib/text';

/** Secondi di brano ascoltabili a ogni tentativo. */
export const BREAKS = [1, 2, 4, 8, 16, 30] as const;
export const MAX_GUESSES = BREAKS.length;
export const SITE_URL = 'https://indovinoconuna.it';

export type Guess = { kind: 'skip' } | { kind: 'wrong'; label: string } | { kind: 'correct'; label: string };

export interface Game {
  /** Seme casuale da cui viene scelta la canzone della partita. */
  key: string;
  guesses: Guess[];
}

export interface Stats {
  /** wins[i] = vittorie al tentativo i+1. */
  wins: number[];
  fails: number;
}

export const isWon = (game: Game): boolean => game.guesses.some((g) => g.kind === 'correct');
export const isFinished = (game: Game): boolean => isWon(game) || game.guesses.length >= MAX_GUESSES;
export const currentStep = (game: Game): number => Math.min(game.guesses.length, MAX_GUESSES - 1);

export function addGuess(game: Game, guess: Guess): Game {
  return isFinished(game) ? game : { ...game, guesses: [...game.guesses, guess] };
}

export function recordResult(stats: Stats, game: Game): Stats {
  const at = game.guesses.findIndex((g) => g.kind === 'correct');
  if (at < 0) return { ...stats, fails: stats.fails + 1 };
  return { ...stats, wins: stats.wins.map((n, i) => (i === at ? n + 1 : n)) };
}

export function score(game: Game): number {
  if (!isWon(game)) return 0;
  return game.guesses.reduce((total, g, i) => (g.kind === 'skip' ? total - (MAX_GUESSES - i) * 2 : total), 100);
}

export function shareText(game: Game): string {
  const points = score(game);
  const speaker = points === 100 ? '🔊' : points === 0 ? '🔇' : points < 50 ? '🔈' : '🔉';
  const boxes = Array.from({ length: MAX_GUESSES }, (_, i) => {
    const g = game.guesses[i];
    return !g ? '⬜' : g.kind === 'skip' ? '⬛️' : g.kind === 'correct' ? '🟩' : '🟥';
  }).join('');
  return `${speaker}${boxes}\n#LIndovinoConUnaGame\n\nGioca su: ${SITE_URL}`;
}

// ---- Persistenza -----------------------------------------------------------

const GAME_KEY = 'icu:game:v3';
const STATS_KEY = 'icu:stats:v3';
const RECENT_KEY = 'icu:recent:v1';
/** Quanti brani ascoltati di recente evitare nelle partite successive. */
const RECENT_MAX = 50;

function isGuess(value: unknown): value is Guess {
  if (!isRecord(value)) return false;
  if (value.kind === 'skip') return true;
  return (value.kind === 'wrong' || value.kind === 'correct') && typeof value.label === 'string';
}

function isGame(value: unknown): value is Game {
  return (
    isRecord(value) &&
    typeof value.key === 'string' &&
    Array.isArray(value.guesses) &&
    value.guesses.length <= MAX_GUESSES &&
    value.guesses.every(isGuess)
  );
}

function isStats(value: unknown): value is Stats {
  return (
    isRecord(value) &&
    Array.isArray(value.wins) &&
    value.wins.length === MAX_GUESSES &&
    value.wins.every((n) => typeof n === 'number' && n >= 0) &&
    typeof value.fails === 'number'
  );
}

export function newGame(): Game {
  return { key: randomSeed(), guesses: [] };
}

/** La partita in corso (anche dopo un ricaricamento), o una nuova. */
export function loadGame(): Game {
  return readJSON(GAME_KEY, isGame) ?? newGame();
}

export function saveGame(game: Game): void {
  writeJSON(GAME_KEY, game);
}

/** Statistiche della v2 (chiave "Game"): le importiamo per non azzerarle. */
function legacyStats(): Stats | null {
  const old = readJSON('Game', isRecord);
  if (!old || !Array.isArray(old.guessList)) return null;
  const wins = Array.from({ length: MAX_GUESSES }, (_, i) => {
    const entry: unknown = (old.guessList as unknown[])[i];
    const count = isRecord(entry) ? entry.count : 0;
    return typeof count === 'number' && count > 0 ? Math.floor(count) : 0;
  });
  const fails = typeof old.fails === 'number' && old.fails > 0 ? Math.floor(old.fails) : 0;
  return { wins, fails };
}

export function loadStats(): Stats {
  return readJSON(STATS_KEY, isStats) ?? legacyStats() ?? { wins: Array<number>(MAX_GUESSES).fill(0), fails: 0 };
}

export function saveStats(stats: Stats): void {
  writeJSON(STATS_KEY, stats);
}

const isIdList = (value: unknown): value is number[] => Array.isArray(value) && value.every((n) => typeof n === 'number');

export function loadRecent(): Set<number> {
  return new Set(readJSON(RECENT_KEY, isIdList) ?? []);
}

export function rememberTrack(id: number): void {
  const recent = [id, ...(readJSON(RECENT_KEY, isIdList) ?? []).filter((n) => n !== id)].slice(0, RECENT_MAX);
  writeJSON(RECENT_KEY, recent);
}
