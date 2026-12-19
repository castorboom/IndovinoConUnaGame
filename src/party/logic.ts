import { languageOf } from '../lib/language';
import { CatalogError, httpsUrl, isTrack, sameSong, trackLabel, type Track } from '../lib/catalog';
import { shuffle, type Rng } from '../lib/rng';
import { isRecord, primaryArtist } from '../lib/text';

export const ROUND_MS = 30_000;
export const MAX_POINTS = 1000;
export const MIN_POINTS = 100;
export const STREAK_BONUS = 50;
export const ROUND_CHOICES = [5, 10, 15, 30] as const;
export const MIN_ROUNDS = 5;
/** Le regole del database non accettano stanze più lunghe. */
export const MAX_ROUNDS = 50;
export const AVATARS = ['🎤', '🎸', '🥁', '🎹', '🎷', '🎺', '🎻', '🎧', '🪩', '🦄', '🐙', '🦊', '🐸', '🐼', '🍕', '🚀'] as const;

/** Niente 0/O e 1/I: i codici si leggono a voce e da lontano. */
export const CODE_ALPHABET = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
export const CODE_LENGTH = 4;

export type Phase = 'lobby' | 'question' | 'reveal' | 'final';

export interface Reveal {
  correct: number;
  title: string;
  artist: string;
  artwork?: string;
}

/** Stato pubblico della stanza: è tutto ciò che i giocatori possono vedere. */
export interface RoomState {
  phase: Phase;
  round: number;
  total: number;
  roundId?: string;
  options?: string[];
  startedAt?: number;
  durationMs?: number;
  reveal?: Reveal;
}

export interface Player {
  name: string;
  avatar: string;
  joinedAt: number;
}

export interface Score {
  score: number;
  delta: number;
  correct: boolean;
  streak: number;
}

export interface Answer {
  choice: number;
  at: number;
}

export interface Round {
  track: Track;
  options: string[];
  correct: number;
}

export function makeCode(): string {
  const bytes = crypto.getRandomValues(new Uint8Array(CODE_LENGTH));
  return Array.from(bytes, (b) => CODE_ALPHABET[b % CODE_ALPHABET.length]).join('');
}

export function cleanCode(input: string): string {
  return [...input.toUpperCase()].filter((c) => CODE_ALPHABET.includes(c)).join('').slice(0, CODE_LENGTH);
}

export function cleanName(input: string): string {
  // Niente caratteri di controllo o di formattazione invisibili nei nomi mostrati sulla TV.
  return input.replace(/[\p{Cc}\p{Cf}]/gu, ' ').replace(/\s+/g, ' ').trim().slice(0, 16).trim();
}

/** Più veloce rispondi, più punti fai; le serie di risposte giuste danno un bonus. */
export function points(elapsedMs: number, streak: number): number {
  const t = Math.min(Math.max(elapsedMs / ROUND_MS, 0), 1);
  const bonus = Math.min(Math.max(streak - 1, 0), 4) * STREAK_BONUS;
  return Math.round(MAX_POINTS - (MAX_POINTS - MIN_POINTS) * t) + bonus;
}

export function scoreRound(
  previous: Record<string, Score>,
  uids: readonly string[],
  answers: Record<string, Answer>,
  correct: number,
  startedAt: number,
): Record<string, Score> {
  const next: Record<string, Score> = {};
  for (const uid of new Set([...Object.keys(previous), ...uids])) {
    const prev = previous[uid] ?? { score: 0, delta: 0, correct: false, streak: 0 };
    const answer = answers[uid];
    const right = answer?.choice === correct;
    const streak = right ? prev.streak + 1 : 0;
    const delta = right && answer ? points(answer.at - startedAt, streak) : 0;
    next[uid] = { score: prev.score + delta, delta, correct: right, streak };
  }
  return next;
}

export interface Rank extends Player, Score {
  uid: string;
  position: number;
}

export function ranking(players: Record<string, Player>, scores: Record<string, Score>): Rank[] {
  const rows = Object.entries(players).map(([uid, player]) => ({
    uid,
    ...player,
    ...(scores[uid] ?? { score: 0, delta: 0, correct: false, streak: 0 }),
  }));
  rows.sort((a, b) => b.score - a.score || a.joinedAt - b.joinedAt);
  return rows.map((row, i) => {
    const first = rows.findIndex((r) => r.score === row.score);
    return { ...row, position: (first < 0 ? i : first) + 1 };
  });
}

/**
 * Costruisce i round: una canzone da indovinare e tre alternative plausibili.
 * Per rendere il gioco più difficile le alternative sono prima di tutto altri
 * titoli dello stesso artista, presi da tutto il catalogo: così bisogna
 * riconoscere il titolo giusto, non solo la voce. Se l'artista non ne ha
 * abbastanza si completano con artisti diversi e, se l'anno è noto, dello
 * stesso periodo. Finché bastano sono tutte nella lingua della canzone:
 * un titolo straniero fra tre italiani si troverebbe per esclusione. `extra` allarga la scelta delle alternative oltre ai brani
 * in gioco (es. tutto il catalogo per un tema piccolo).
 */
export function buildRounds(pools: readonly Track[][], total: number, rnd: Rng = Math.random, extra: readonly Track[] = []): Round[] {
  const usable = pools.filter((p) => p.length > 0);
  const playable = usable.flat();
  const all = [...playable, ...extra.filter((t) => !playable.includes(t))];
  if (all.length < 4) throw new CatalogError('empty');
  const language = languageOf(all);
  const used: Track[] = [];
  const fresh = (list: readonly Track[]) => list.filter((t) => !used.some((u) => sameSong(u, t)));
  const rounds: Round[] = [];

  for (let i = 0; i < total; i++) {
    const pool = usable[i % usable.length] ?? [];
    let candidates = fresh(pool.slice(0, 25));
    if (!candidates.length) candidates = fresh(playable);
    const track = candidates[Math.floor(rnd() * candidates.length)];
    if (!track) break;
    used.push(track);

    const decoys: Track[] = [];
    const add = (list: readonly Track[], count: number) => {
      for (const t of shuffle(list, rnd)) {
        if (decoys.length >= count) return;
        if ([track, ...decoys].some((x) => sameSong(x, t) || trackLabel(x) === trackLabel(t))) continue;
        decoys.push(t);
      }
    };
    // Prima gli altri titoli dello stesso artista (anche fuori dai tag scelti),
    // poi artisti diversi: dello stesso periodo se l'anno è noto.
    const artist = primaryArtist(track.artist);
    const sameArtist = all.filter((t) => primaryArtist(t.artist) === artist);
    const others = all.filter((t) => !pool.includes(t) && primaryArtist(t.artist) !== artist);
    const near = (t: Track) => track.year !== undefined && t.year !== undefined && Math.abs(t.year - track.year) <= 5;
    const alike = (t: Track) => language(t) === language(track);
    add([...pool, ...sameArtist].filter(alike), 3);
    add(others.filter((t) => near(t) && alike(t)), 3);
    add(others.filter(alike), 3);
    // Nella stessa lingua non ce n'è abbastanza: va bene qualunque brano.
    add([...pool, ...sameArtist], 3);
    add(others.filter(near), 3);
    add(others, 3);
    add(all, 3);
    if (decoys.length < 3) break;

    const options = shuffle([track, ...decoys], rnd);
    rounds.push({ track, options: options.map(trackLabel), correct: options.indexOf(track) });
  }
  if (!rounds.length) throw new CatalogError('empty');
  return rounds;
}

// ---- Validazione dei dati letti dal database (mai fidarsi della rete) -------

const PHASES: readonly string[] = ['lobby', 'question', 'reveal', 'final'];
const str = (v: unknown, max: number): v is string => typeof v === 'string' && v.length <= max;
const num = (v: unknown): v is number => typeof v === 'number' && Number.isFinite(v);

export function safeArtwork(value: unknown): string | undefined {
  if (!str(value, 400)) return undefined;
  try {
    const url = new URL(value);
    return url.protocol === 'https:' && url.hostname.endsWith('.mzstatic.com') ? url.href : undefined;
  } catch {
    return undefined;
  }
}

export function parseState(value: unknown): RoomState | null {
  if (!isRecord(value) || !str(value.phase, 10) || !PHASES.includes(value.phase)) return null;
  if (!num(value.round) || !num(value.total)) return null;
  const state: RoomState = { phase: value.phase as Phase, round: value.round, total: value.total };
  if (str(value.roundId, 8)) state.roundId = value.roundId;
  if (num(value.startedAt)) state.startedAt = value.startedAt;
  if (num(value.durationMs)) state.durationMs = value.durationMs;
  const options = Array.isArray(value.options) ? value.options : isRecord(value.options) ? Object.values(value.options) : null;
  if (options && options.length === 4 && options.every((o) => str(o, 160))) state.options = options as string[];
  const r = value.reveal;
  if (isRecord(r) && num(r.correct) && str(r.title, 200) && str(r.artist, 200)) {
    state.reveal = { correct: r.correct, title: r.title, artist: r.artist, artwork: safeArtwork(r.artwork) };
  }
  return state;
}

export function parsePlayer(value: unknown): Player | null {
  if (!isRecord(value) || !str(value.name, 16) || !str(value.avatar, 8) || !num(value.joinedAt)) return null;
  return { name: value.name, avatar: value.avatar, joinedAt: value.joinedAt };
}

export function parseScore(value: unknown): Score | null {
  if (!isRecord(value) || !num(value.score) || !num(value.delta) || !num(value.streak)) return null;
  return { score: value.score, delta: value.delta, correct: value.correct === true, streak: value.streak };
}

export function parseAnswer(value: unknown): Answer | null {
  if (!isRecord(value) || !num(value.choice) || !num(value.at)) return null;
  return { choice: value.choice, at: value.at };
}

function parseMap<T>(parse: (v: unknown) => T | null) {
  return (value: unknown): Record<string, T> => {
    const out: Record<string, T> = {};
    if (!isRecord(value)) return out;
    for (const [key, raw] of Object.entries(value)) {
      const item = parse(raw);
      if (item) out[key] = item;
    }
    return out;
  };
}

export const parsePlayers = parseMap(parsePlayer);
export const parseScores = parseMap(parseScore);
export const parseAnswers = parseMap(parseAnswer);
export const parseString = (value: unknown): string | null => (typeof value === 'string' ? value : null);

export function isRound(value: unknown): value is Round {
  return (
    isRecord(value) &&
    isTrack(value.track) &&
    Array.isArray(value.options) &&
    value.options.length === 4 &&
    value.options.every((o) => typeof o === 'string') &&
    num(value.correct)
  );
}

// ---- Modalità «in presenza» --------------------------------------------------

/** Secondi ascoltabili a ogni passo, come nel gioco classico. */
export const STEPS = [1, 2, 4, 8, 16, 30] as const;
/** Punti per chi indovina al passo i: prima si indovina, più si guadagna. */
export const STEP_POINTS = [6, 5, 4, 3, 2, 1] as const;
export const stepSeconds = (step: number): number => STEPS[Math.min(Math.max(step, 0), STEPS.length - 1)] ?? 30;
export const stepPoints = (step: number): number => STEP_POINTS[Math.min(Math.max(step, 0), STEP_POINTS.length - 1)] ?? 1;

// ---- Schermo proiettato -------------------------------------------------------

export type PartyMode = 'online' | 'offline';

export interface ScreenPlayer {
  id: string;
  name: string;
  avatar: string;
  score: number;
  delta: number;
  streak: number;
  position: number;
}

export interface ScreenAudio {
  /** Cambia a ogni nuovo ascolto. */
  id: string;
  src: string;
  /** Secondi da riprodurre. */
  limit: number;
  playing: boolean;
}

/**
 * Tutto ciò che lo Schermo deve mostrare. Lo produce la Regia e viaggia su
 * BroadcastChannel, Presentation API (Cast) o database: mai la risposta esatta
 * prima della rivelazione.
 */
export interface ScreenSnapshot {
  mode: PartyMode;
  phase: Phase;
  code?: string;
  round: number;
  total: number;
  players: ScreenPlayer[];
  options?: string[];
  answered?: number;
  step?: number;
  reveal?: Reveal & { winner?: string };
  audio?: ScreenAudio;
  /** true = l'audio deve uscire dallo Schermo (e non dal dispositivo della Regia). */
  screenAudio: boolean;
}

export function toScreenPlayers(rows: readonly Rank[]): ScreenPlayer[] {
  return rows.slice(0, 30).map((r) => ({ id: r.uid, name: r.name, avatar: r.avatar, score: r.score, delta: r.delta, streak: r.streak, position: r.position }));
}

function parseScreenPlayer(v: unknown): ScreenPlayer | null {
  if (!isRecord(v) || !str(v.id, 128) || !str(v.name, 16) || !str(v.avatar, 8)) return null;
  if (!num(v.score) || !num(v.delta) || !num(v.streak) || !num(v.position)) return null;
  return { id: v.id, name: v.name, avatar: v.avatar, score: v.score, delta: v.delta, streak: v.streak, position: v.position };
}

/** Valida un'istantanea ricevuta (oggetto o JSON): la sorgente non è fidata. */
export function parseSnapshot(input: unknown): ScreenSnapshot | null {
  let v: unknown = input;
  if (typeof input === 'string') {
    if (input.length > 12000) return null;
    try {
      v = JSON.parse(input);
    } catch {
      return null;
    }
  }
  if (!isRecord(v) || (v.mode !== 'online' && v.mode !== 'offline')) return null;
  if (!str(v.phase, 10) || !PHASES.includes(v.phase) || !num(v.round) || !num(v.total) || !Array.isArray(v.players)) return null;
  const snap: ScreenSnapshot = {
    mode: v.mode,
    phase: v.phase as Phase,
    round: v.round,
    total: v.total,
    players: v.players.slice(0, 30).map(parseScreenPlayer).filter((p): p is ScreenPlayer => p !== null),
    screenAudio: v.screenAudio === true,
  };
  if (str(v.code, CODE_LENGTH) && cleanCode(v.code) === v.code && v.code.length === CODE_LENGTH) snap.code = v.code;
  if (Array.isArray(v.options) && v.options.length === 4 && v.options.every((o) => str(o, 160))) snap.options = v.options as string[];
  if (num(v.answered)) snap.answered = v.answered;
  if (num(v.step)) snap.step = v.step;
  const r = v.reveal;
  if (isRecord(r) && num(r.correct) && str(r.title, 200) && str(r.artist, 200)) {
    snap.reveal = { correct: r.correct, title: r.title, artist: r.artist, artwork: safeArtwork(r.artwork) };
    if (str(r.winner, 16)) snap.reveal.winner = r.winner;
  }
  const a = v.audio;
  if (isRecord(a) && str(a.id, 40) && num(a.limit)) {
    const src = httpsUrl(a.src, ['apple.com', 'mzstatic.com']);
    if (src) snap.audio = { id: a.id, src, limit: Math.min(Math.max(a.limit, 0), 30), playing: a.playing === true };
  }
  return snap;
}
