import { signInAnonymously } from 'firebase/auth';
import { get, onValue, ref, remove, serverTimestamp, set, update } from 'firebase/database';
import { useEffect, useState } from 'react';
import { auth, db as maybeDb } from './firebase';
import { makeCode, type Reveal, type Score } from './logic';

function database() {
  if (!maybeDb) throw new Error('Firebase non configurato');
  return maybeDb;
}

const roomRef = (code: string, path = '') => ref(database(), `rooms/${code}${path ? `/${path}` : ''}`);

export async function signIn(): Promise<string> {
  if (!auth) throw new Error('Firebase non configurato');
  await auth.authStateReady();
  const user = auth.currentUser ?? (await signInAnonymously(auth)).user;
  return user.uid;
}

// ---- Host -------------------------------------------------------------------

export async function createRoom(uid: string, total: number): Promise<string> {
  let lastError: unknown;
  for (let attempt = 0; attempt < 6; attempt++) {
    const code = makeCode();
    try {
      // Le regole rifiutano la scrittura se il codice è già di un'altra stanza attiva.
      await set(roomRef(code), {
        meta: { host: uid, createdAt: serverTimestamp() },
        state: { phase: 'lobby', round: 0, total },
      });
      return code;
    } catch (err) {
      lastError = err;
    }
  }
  throw lastError;
}

export async function isHostOf(code: string, uid: string): Promise<boolean> {
  try {
    return (await get(roomRef(code, 'meta/host'))).val() === uid;
  } catch {
    return false;
  }
}

export function startQuestion(code: string, round: number, total: number, options: string[], durationMs: number): Promise<void> {
  return set(roomRef(code, 'state'), {
    phase: 'question',
    round,
    roundId: `r${round}`,
    total,
    options,
    startedAt: serverTimestamp(),
    durationMs,
  });
}

export function publishReveal(
  code: string,
  round: number,
  total: number,
  options: string[],
  reveal: Reveal,
  scores: Record<string, Score>,
): Promise<void> {
  const clean: Reveal = { correct: reveal.correct, title: reveal.title.slice(0, 200), artist: reveal.artist.slice(0, 200) };
  if (reveal.artwork) clean.artwork = reveal.artwork;
  return update(roomRef(code), {
    state: { phase: 'reveal', round, roundId: `r${round}`, total, options, reveal: clean },
    scores,
  });
}

export function publishFinal(code: string, round: number, total: number): Promise<void> {
  return set(roomRef(code, 'state'), { phase: 'final', round, total });
}

/** Riporta la stanza in sala d'attesa azzerando punteggi e risposte. */
export function resetRoom(code: string, total: number): Promise<void> {
  return update(roomRef(code), { state: { phase: 'lobby', round: 0, total }, scores: null, answers: null });
}

export function kickPlayer(code: string, uid: string): Promise<void> {
  return update(roomRef(code), { [`players/${uid}`]: null, [`scores/${uid}`]: null });
}

/** Istantanea (JSON) di ciò che deve mostrare lo Schermo collegato tramite codice. */
export function publishScreen(code: string, json: string): Promise<void> {
  return set(roomRef(code, 'screen'), json);
}

export function closeRoom(code: string): Promise<void> {
  return remove(roomRef(code));
}

// ---- Giocatore ---------------------------------------------------------------

export async function roomExists(code: string): Promise<boolean> {
  return (await get(roomRef(code, 'meta/host'))).exists();
}

export async function hasJoined(code: string, uid: string): Promise<boolean> {
  try {
    return (await get(roomRef(code, `players/${uid}`))).exists();
  } catch {
    return false;
  }
}

export function joinRoom(code: string, uid: string, name: string, avatar: string): Promise<void> {
  return set(roomRef(code, `players/${uid}`), { name, avatar, joinedAt: serverTimestamp() });
}

export function leaveRoom(code: string, uid: string): Promise<void> {
  return remove(roomRef(code, `players/${uid}`));
}

/** Le regole accettano una sola risposta per round, con l'orario del server. */
export function sendAnswer(code: string, roundId: string, uid: string, choice: number): Promise<void> {
  return set(roomRef(code, `answers/${roundId}/${uid}`), { choice, at: serverTimestamp() });
}

// ---- Sottoscrizioni -------------------------------------------------------------

/**
 * Valore in tempo reale di un nodo della stanza.
 * `undefined` = non ancora caricato; `parse` deve essere una funzione stabile.
 */
export function useRoomValue<T>(code: string | null, path: string | null, parse: (value: unknown) => T): T | undefined {
  const key = code && path !== null ? `${code}/${path}` : null;
  const [snap, setSnap] = useState<{ key: string; value: T } | null>(null);
  useEffect(() => {
    if (!key || !maybeDb) return;
    return onValue(
      ref(maybeDb, `rooms/${key}`),
      (s) => setSnap({ key, value: parse(s.val()) }),
      () => setSnap({ key, value: parse(null) }),
    );
  }, [key, parse]);
  return snap && snap.key === key ? snap.value : undefined;
}

/** Differenza (ms) tra l'orologio del server e quello locale. */
export function useServerOffset(): number {
  const [offset, setOffset] = useState(0);
  useEffect(() => {
    if (!maybeDb) return;
    return onValue(ref(maybeDb, '.info/serverTimeOffset'), (s) => {
      const value: unknown = s.val();
      setOffset(typeof value === 'number' ? value : 0);
    });
  }, []);
  return offset;
}

