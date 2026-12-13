import { useEffect, useState, type FormEvent } from 'react';
import { navigate } from '../lib/router';
import { readJSON, remove, writeJSON } from '../lib/storage';
import { isRecord } from '../lib/text';
import {
  AVATARS,
  cleanCode,
  cleanName,
  CODE_LENGTH,
  parseAnswer,
  parsePlayer,
  parsePlayers,
  parseScores,
  parseState,
  parseString,
  ranking,
  ROUND_MS,
  type RoomState,
} from './logic';
import { hasJoined, joinRoom, leaveRoom, roomExists, sendAnswer, signIn, useRoomValue, useServerOffset } from './room';
import { LETTERS, Notice, OPTION_COLORS, Screen } from './ui';

interface Session {
  code: string;
  name: string;
  avatar: string;
}

const SESSION_KEY = 'icu:player:v1';
const isSession = (v: unknown): v is Session =>
  isRecord(v) && typeof v.code === 'string' && typeof v.name === 'string' && typeof v.avatar === 'string';

function JoinForm({ uid, initialCode, onJoined }: { uid: string; initialCode: string; onJoined: (s: Session) => void }) {
  const saved = readJSON(SESSION_KEY, isSession);
  const [code, setCode] = useState(initialCode);
  const [name, setName] = useState(saved?.name ?? '');
  const [avatar, setAvatar] = useState<string>(saved?.avatar ?? AVATARS[Math.floor(Math.random() * AVATARS.length)] ?? '🎤');
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const submit = async (e: FormEvent) => {
    e.preventDefault();
    const nick = cleanName(name);
    if (code.length !== CODE_LENGTH || !nick) return;
    setBusy(true);
    setError(null);
    try {
      if (!(await roomExists(code))) {
        setError('Stanza non trovata: controlla il codice sullo schermo.');
        return;
      }
      await joinRoom(code, uid, nick, avatar);
      onJoined({ code, name: nick, avatar });
    } catch {
      setError('Non riesco a entrare nella stanza. Riprova.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Screen>
      <h1 className="text-center text-3xl font-extrabold">Partecipa</h1>
      <form onSubmit={submit} className="mt-6 flex flex-col gap-5">
        <label className="flex flex-col gap-2">
          <span className="text-sm font-semibold tracking-widest text-line uppercase">Codice stanza</span>
          <input
            value={code}
            onChange={(e) => setCode(cleanCode(e.target.value))}
            inputMode="text"
            autoCapitalize="characters"
            autoComplete="off"
            autoCorrect="off"
            spellCheck={false}
            placeholder="ABCD"
            aria-label="Codice stanza"
            className="rounded-xl border border-mg bg-surface px-4 py-3 text-center text-4xl font-black tracking-[0.4em] uppercase"
          />
        </label>
        <label className="flex flex-col gap-2">
          <span className="text-sm font-semibold tracking-widest text-line uppercase">Il tuo nome</span>
          <input
            value={name}
            onChange={(e) => setName(e.target.value.slice(0, 16))}
            maxLength={16}
            autoComplete="nickname"
            placeholder="Come ti chiami?"
            aria-label="Il tuo nome"
            className="rounded-xl border border-mg bg-surface px-4 py-3 text-xl"
          />
        </label>
        <fieldset>
          <legend className="mb-2 text-sm font-semibold tracking-widest text-line uppercase">Avatar</legend>
          <div className="grid grid-cols-8 gap-2">
            {AVATARS.map((a) => (
              <button
                key={a}
                type="button"
                aria-pressed={a === avatar}
                onClick={() => setAvatar(a)}
                className={`aspect-square cursor-pointer rounded-xl text-2xl ${a === avatar ? 'bg-brand ring-2 ring-white' : 'bg-surface'}`}
              >
                {a}
              </button>
            ))}
          </div>
        </fieldset>
        {error && <Notice>{error}</Notice>}
        <button type="submit" className="btn btn-brand py-4! text-lg!" disabled={busy || code.length !== CODE_LENGTH || !cleanName(name)}>
          {busy ? 'Entro…' : 'Entra'}
        </button>
      </form>
    </Screen>
  );
}

function TimeBar({ state, offset }: { state: RoomState; offset: number }) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 200);
    return () => clearInterval(id);
  }, []);
  const duration = state.durationMs ?? ROUND_MS;
  const left = state.startedAt ? Math.min(Math.max(1 - (now + offset - state.startedAt) / duration, 0), 1) : 1;
  return (
    <div className="h-2 w-full overflow-hidden rounded-full bg-mg" aria-hidden="true">
      <div className="h-full bg-brand-light transition-[width] duration-200 ease-linear" style={{ width: `${left * 100}%` }} />
    </div>
  );
}

function Game({ uid, session, onLeave }: { uid: string; session: Session; onLeave: (removeFromRoom: boolean) => void }) {
  const { code } = session;
  const offset = useServerOffset();
  const host = useRoomValue(code, 'meta/host', parseString);
  const state = useRoomValue(code, 'state', parseState);
  const me = useRoomValue(code, `players/${uid}`, parsePlayer);
  const players = useRoomValue(code, 'players', parsePlayers);
  const scores = useRoomValue(code, 'scores', parseScores);
  const roundId = state?.phase === 'question' || state?.phase === 'reveal' ? (state.roundId ?? null) : null;
  const saved = useRoomValue(code, roundId ? `answers/${roundId}/${uid}` : null, parseAnswer);
  const [sent, setSent] = useState<{ roundId: string; choice: number } | null>(null);

  const choice = sent && sent.roundId === roundId ? sent.choice : (saved?.choice ?? null);
  const rank = ranking(players ?? {}, scores ?? {}).find((r) => r.uid === uid);

  const header = (
    <header className="flex items-center justify-between gap-3 border-b border-mg px-4 py-3 pt-[max(0.75rem,env(safe-area-inset-top))]">
      <span className="truncate text-lg font-bold">
        {session.avatar} {session.name}
      </span>
      <span className="flex items-center gap-3">
        <span className="font-bold tabular-nums">{rank?.score ?? 0} pt</span>
        <button type="button" className="text-sm text-line underline" onClick={() => onLeave(true)}>
          Esci
        </button>
      </span>
    </header>
  );

  let body;
  if (host === undefined || state === undefined || me === undefined) {
    body = <p className="text-center text-line">Mi collego…</p>;
  } else if (host === null || state === null) {
    body = (
      <div className="space-y-4 text-center">
        <p className="text-2xl font-bold">La stanza è stata chiusa</p>
        <button type="button" className="btn btn-brand" onClick={() => onLeave(false)}>
          Torna indietro
        </button>
      </div>
    );
  } else if (me === null) {
    body = (
      <div className="space-y-4 text-center">
        <p className="text-2xl font-bold">Non sei più in questa stanza</p>
        <button type="button" className="btn btn-brand" onClick={() => onLeave(false)}>
          Rientra
        </button>
      </div>
    );
  } else if (state.phase === 'lobby') {
    body = (
      <div className="text-center">
        <p className="animate-pop text-7xl">{session.avatar}</p>
        <p className="mt-4 text-3xl font-extrabold">Sei dentro!</p>
        <p className="mt-2 text-line">Guarda lo schermo: la partita sta per iniziare…</p>
      </div>
    );
  } else if (state.phase === 'question' && state.options && roundId) {
    const options = state.options;
    body =
      choice !== null ? (
        <div className="text-center">
          <p className={`mx-auto flex h-24 w-24 items-center justify-center rounded-3xl text-5xl font-black ${OPTION_COLORS[choice] ?? ''}`}>
            {LETTERS[choice]}
          </p>
          <p className="mt-4 text-2xl font-bold">Risposta inviata!</p>
          <p className="mt-1 text-line">{options[choice]}</p>
        </div>
      ) : (
        <div className="flex w-full flex-grow flex-col gap-3 self-stretch">
          <p className="text-center text-sm font-semibold tracking-widest text-line uppercase">
            Canzone {state.round + 1} di {state.total}
          </p>
          <TimeBar key={roundId} state={state} offset={offset} />
          <div className="grid flex-grow grid-cols-1 gap-3 landscape:grid-cols-2 md:grid-cols-2">
            {options.map((label, i) => (
              <button
                key={i}
                type="button"
                className={`flex cursor-pointer items-center gap-4 rounded-2xl p-4 text-left text-lg font-bold text-white active:scale-95 md:text-2xl ${OPTION_COLORS[i] ?? ''}`}
                onClick={() => {
                  setSent({ roundId, choice: i });
                  sendAnswer(code, roundId, uid, i).catch(() => {
                    /* round già chiuso o risposta già inviata: vale ciò che ha il server */
                  });
                }}
              >
                <span className="flex h-11 w-11 flex-none items-center justify-center rounded-xl bg-black/25 text-2xl font-black">
                  {LETTERS[i]}
                </span>
                <span>{label}</span>
              </button>
            ))}
          </div>
        </div>
      );
  } else if (state.phase === 'reveal' && state.reveal) {
    const right = choice === state.reveal.correct;
    body = (
      <div className="text-center">
        <p className="animate-pop text-7xl">{right ? '✅' : choice === null ? '⏱️' : '❌'}</p>
        <p className="mt-3 text-3xl font-extrabold">{right ? 'Esatto!' : choice === null ? 'Tempo scaduto' : 'Sbagliato'}</p>
        {right && rank && <p className="mt-1 text-2xl font-bold text-brand-light">+{rank.delta} punti</p>}
        {right && rank && rank.streak > 1 && <p className="text-line">🔥 Serie di {rank.streak}</p>}
        <p className="mt-5 text-line">Era:</p>
        <p className="text-xl font-bold">{state.reveal.title}</p>
        <p className="text-line">{state.reveal.artist}</p>
        {rank && <p className="mt-5 text-lg">Sei {rank.position}° in classifica</p>}
      </div>
    );
  } else if (state.phase === 'final') {
    body = (
      <div className="text-center">
        <p className="animate-pop text-7xl">{rank?.position === 1 ? '🏆' : '🎉'}</p>
        <p className="mt-3 text-3xl font-extrabold">Partita finita!</p>
        {rank && (
          <p className="mt-2 text-xl">
            {rank.position}° posto con <b>{rank.score}</b> punti
          </p>
        )}
        <p className="mt-4 text-line">Resta qui: l'host può avviare una nuova partita.</p>
      </div>
    );
  } else {
    body = <p className="text-center text-line">In attesa…</p>;
  }

  return (
    <div className="flex h-full flex-col">
      {header}
      <main className="flex flex-grow flex-col items-center justify-center p-4 pb-[max(1rem,env(safe-area-inset-bottom))]" aria-live="polite">
        {body}
      </main>
    </div>
  );
}

export default function Player({ initialCode }: { initialCode: string }) {
  const [uid, setUid] = useState<string | null>(null);
  const [session, setSession] = useState<Session | null>(null);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const id = await signIn();
        const saved = readJSON(SESSION_KEY, isSession);
        const resume = saved && saved.code && (!initialCode || saved.code === initialCode) && (await hasJoined(saved.code, id)) ? saved : null;
        if (!alive) return;
        setSession(resume);
        setUid(id);
      } catch {
        if (alive) setFailed(true);
      }
    })();
    return () => {
      alive = false;
    };
  }, [initialCode]);

  if (failed) {
    return (
      <Screen>
        <Notice>Non riesco a collegarmi al server di gioco. Controlla la connessione e ricarica la pagina.</Notice>
      </Screen>
    );
  }
  if (!uid) return <p className="m-6 text-center">Mi collego…</p>;

  if (!session) {
    return (
      <JoinForm
        uid={uid}
        initialCode={initialCode}
        onJoined={(s) => {
          writeJSON(SESSION_KEY, s);
          setSession(s);
          navigate(`/party/play/${s.code}`, true);
        }}
      />
    );
  }

  return (
    <Game
      key={session.code}
      uid={uid}
      session={session}
      onLeave={(removeFromRoom) => {
        if (removeFromRoom) leaveRoom(session.code, uid).catch(() => undefined);
        remove(SESSION_KEY);
        writeJSON(SESSION_KEY, { code: '', name: session.name, avatar: session.avatar });
        setSession(null);
        navigate('/party/play', true);
      }}
    />
  );
}
