import QRCode from 'qrcode';
import { useCallback, useEffect, useRef, useState } from 'react';
import { ExpandIcon, CloseIcon } from '../components/icons';
import { ARTISTS } from '../lib/artists';
import { CatalogError, tracksByArtist, type Track } from '../lib/catalog';
import { navigate } from '../lib/router';
import { shuffle } from '../lib/rng';
import { readJSON, remove, writeJSON } from '../lib/storage';
import { isRecord } from '../lib/text';
import {
  buildRounds,
  isRound,
  parseAnswers,
  parsePlayers,
  parseScore,
  parseState,
  points,
  ranking,
  ROUND_CHOICES,
  ROUND_MS,
  scoreRound,
  type Answer,
  type Phase,
  type Player,
  type Rank,
  type RoomState,
  type Round,
  type Score,
} from './logic';
import {
  closeRoom,
  createRoom,
  isHostOf,
  kickPlayer,
  publishFinal,
  publishReveal,
  resetRoom,
  signIn,
  startQuestion,
  useRoomValue,
  useServerOffset,
} from './room';
import { Equalizer, LETTERS, Notice, OPTION_COLORS, Screen } from './ui';

/** Stato della partita: vive solo sul dispositivo dell'host (risposte esatte comprese). */
interface Save {
  code: string;
  total: number;
  rounds: Round[];
  index: number;
  phase: Phase;
  scores: Record<string, Score>;
}

const SAVE_KEY = 'icu:host:v1';

function isSave(v: unknown): v is Save {
  return (
    isRecord(v) &&
    typeof v.code === 'string' &&
    typeof v.total === 'number' &&
    typeof v.index === 'number' &&
    typeof v.phase === 'string' &&
    Array.isArray(v.rounds) &&
    v.rounds.every(isRound) &&
    isRecord(v.scores) &&
    Object.values(v.scores).every((s) => parseScore(s) !== null)
  );
}

async function prepareRounds(total: number, signal: AbortSignal, onProgress: (done: number, all: number) => void): Promise<Round[]> {
  const artists = shuffle(ARTISTS).slice(0, total + 2);
  const pools: Track[][] = [];
  let failure: unknown;
  for (const [i, artist] of artists.entries()) {
    try {
      pools.push(await tracksByArtist(artist, signal));
    } catch (err) {
      if (signal.aborted || !(err instanceof CatalogError)) throw err;
      failure = err;
      break; // usiamo ciò che abbiamo già scaricato
    }
    onProgress(i + 1, artists.length);
  }
  try {
    return buildRounds(pools, total);
  } catch (err) {
    throw failure ?? err;
  }
}

function useWakeLock(active: boolean): void {
  useEffect(() => {
    if (!active || !('wakeLock' in navigator)) return;
    let lock: WakeLockSentinel | null = null;
    const acquire = () => {
      if (document.visibilityState !== 'visible') return;
      navigator.wakeLock.request('screen').then(
        (l) => (lock = l),
        () => undefined,
      );
    };
    acquire();
    document.addEventListener('visibilitychange', acquire);
    return () => {
      document.removeEventListener('visibilitychange', acquire);
      void lock?.release();
    };
  }, [active]);
}

/** Su TV il testo deve essere leggibile da lontano: scaliamo l'unità `rem`. */
function useTvScale(): void {
  useEffect(() => {
    const root = document.documentElement;
    root.style.fontSize = 'clamp(16px, 2.1vmin, 44px)';
    return () => {
      root.style.fontSize = '';
    };
  }, []);
}

function toggleFullscreen(): void {
  if (document.fullscreenElement) void document.exitFullscreen();
  else void document.documentElement.requestFullscreen?.().catch(() => undefined);
}

function Leaderboard({ rows, showDelta, limit = 8 }: { rows: Rank[]; showDelta: boolean; limit?: number }) {
  return (
    <ol className="space-y-2" aria-label="Classifica">
      {rows.slice(0, limit).map((r) => (
        <li key={r.uid} className="flex items-center gap-3 rounded-xl bg-surface px-4 py-2 text-xl">
          <span className="w-8 font-black text-line tabular-nums">{r.position}</span>
          <span className="text-2xl">{r.avatar}</span>
          <span className="min-w-0 flex-1 truncate font-bold">{r.name}</span>
          {showDelta && r.delta > 0 && <span className="font-bold text-brand-light">+{r.delta}</span>}
          {showDelta && r.streak > 1 && <span title={`Serie di ${r.streak}`}>🔥</span>}
          <span className="w-20 text-right font-black tabular-nums">{r.score}</span>
        </li>
      ))}
      {rows.length > limit && <li className="text-center text-line">…e altri {rows.length - limit}</li>}
    </ol>
  );
}

function Options({ options, correct }: { options: string[]; correct?: number }) {
  return (
    <ul className="grid grid-cols-1 gap-3 md:grid-cols-2">
      {options.map((label, i) => (
        <li
          key={i}
          className={`flex items-center gap-4 rounded-2xl p-4 text-xl font-bold transition ${OPTION_COLORS[i] ?? ''} ${
            correct !== undefined && correct !== i ? 'opacity-25' : ''
          } ${correct === i ? 'ring-4 ring-white' : ''}`}
        >
          <span className="flex h-11 w-11 flex-none items-center justify-center rounded-xl bg-black/25 text-2xl font-black">
            {LETTERS[i]}
          </span>
          <span>{label}</span>
          {correct === i && <span className="ml-auto text-3xl">✓</span>}
        </li>
      ))}
    </ul>
  );
}

function Lobby({
  code,
  players,
  ready,
  status,
  onStart,
  onKick,
}: {
  code: string;
  players: Rank[];
  ready: boolean;
  status: string | null;
  onStart: () => void;
  onKick: (uid: string) => void;
}) {
  const joinUrl = `${location.origin}/party/play/${code}`;
  const [qr, setQr] = useState<string | null>(null);
  useEffect(() => {
    let alive = true;
    QRCode.toDataURL(joinUrl, { margin: 1, width: 640, errorCorrectionLevel: 'M' }).then(
      (url) => alive && setQr(url),
      () => undefined,
    );
    return () => {
      alive = false;
    };
  }, [joinUrl]);

  return (
    <div className="grid flex-grow items-center gap-8 md:grid-cols-[auto_1fr]">
      <section className="flex flex-col items-center text-center">
        <p className="text-xl text-line">Inquadra il QR oppure vai su</p>
        <p className="text-2xl font-bold">{location.host}/party</p>
        {qr && <img src={qr} alt="Codice QR per entrare nella stanza" width="320" height="320" className="mt-4 h-64 w-64 rounded-2xl bg-white p-2" />}
        <p className="mt-4 text-xl text-line">e inserisci il codice</p>
        <p className="text-7xl font-black tracking-[0.25em] text-brand-light" data-testid="room-code">
          {code}
        </p>
      </section>
      <section className="flex h-full flex-col">
        <h2 className="text-3xl font-extrabold">
          Giocatori <span className="text-line">({players.length})</span>
        </h2>
        <ul className="mt-4 flex flex-grow flex-wrap content-start gap-3" aria-live="polite">
          {players.map((p) => (
            <li key={p.uid} className="flex animate-pop items-center gap-2 rounded-full bg-surface py-2 pr-2 pl-4 text-xl font-bold">
              <span className="text-2xl">{p.avatar}</span>
              {p.name}
              <button type="button" className="icon-btn text-line!" aria-label={`Rimuovi ${p.name}`} onClick={() => onKick(p.uid)}>
                <CloseIcon width="18" height="18" />
              </button>
            </li>
          ))}
          {!players.length && <li className="text-xl text-line">In attesa dei giocatori…</li>}
        </ul>
        <div className="mt-6 flex flex-wrap items-center gap-4">
          <button type="button" className="btn btn-brand px-8! py-4! text-xl!" disabled={!ready || !players.length} onClick={onStart} autoFocus>
            Inizia la partita
          </button>
          {status && (
            <span className="text-line" role="status">
              {status}
            </span>
          )}
        </div>
      </section>
    </div>
  );
}

export default function Host() {
  useTvScale();
  const [uid, setUid] = useState<string | null>(null);
  const [save, setSave] = useState<Save | null>(null);
  const [booted, setBooted] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [status, setStatus] = useState<string | null>(null);
  const [rounds, setRounds] = useState<number>(ROUND_CHOICES[1]);
  const [busy, setBusy] = useState(false);
  const [audioFailed, setAudioFailed] = useState(false);
  const [elapsed, setElapsed] = useState(0);
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const revealedRef = useRef<string | null>(null);

  const code = save?.code ?? null;
  const offset = useServerOffset();
  const players = useRoomValue(code, 'players', parsePlayers);
  const state = useRoomValue(code, 'state', parseState);
  const roundId = save ? `r${save.index}` : null;
  const answers = useRoomValue(code, save?.phase === 'question' ? `answers/${roundId}` : null, parseAnswers);

  // I callback asincroni leggono sempre i valori più recenti da qui.
  const live = useRef<{ save: Save | null; players: Record<string, Player>; answers: Record<string, Answer>; state: RoomState | null; offset: number }>({
    save: null,
    players: {},
    answers: {},
    state: null,
    offset: 0,
  });
  useEffect(() => {
    live.current = { save, players: players ?? {}, answers: answers ?? {}, state: state ?? null, offset };
  });

  useWakeLock(Boolean(save));

  // Avvio: accesso anonimo e ripresa di un'eventuale partita in corso.
  useEffect(() => {
    let alive = true;
    (async () => {
      try {
        const id = await signIn();
        const saved = readJSON(SAVE_KEY, isSave);
        const restored = saved && (await isHostOf(saved.code, id)) ? saved : null;
        if (!alive) return;
        if (saved && !restored) remove(SAVE_KEY);
        setUid(id);
        setSave(restored);
      } catch {
        if (alive) setError('Non riesco a collegarmi al server di gioco. Controlla la connessione e ricarica.');
      } finally {
        if (alive) setBooted(true);
      }
    })();
    return () => {
      alive = false;
    };
  }, []);

  useEffect(() => {
    if (save) writeJSON(SAVE_KEY, save);
  }, [save]);

  // In sala d'attesa prepariamo la playlist, così «Inizia» fa partire subito l'audio.
  const needsPlaylist = save?.phase === 'lobby' && save.rounds.length === 0;
  const wanted = save?.total ?? 0;
  const [prepTry, setPrepTry] = useState(0);
  useEffect(() => {
    if (!needsPlaylist) return;
    const ctrl = new AbortController();
    prepareRounds(wanted, ctrl.signal, (done, all) => setStatus(`Preparo la playlist… ${done}/${all}`)).then(
      (list) => {
        setStatus(null);
        setError(null);
        setSave((s) => (s && s.phase === 'lobby' ? { ...s, rounds: list, total: list.length } : s));
      },
      (err: unknown) => {
        if (ctrl.signal.aborted) return;
        setStatus(null);
        setError(
          err instanceof CatalogError && err.kind === 'rate'
            ? 'Il catalogo musicale ha ricevuto troppe richieste: attendi un minuto e riprova.'
            : 'Non riesco a scaricare le canzoni: controlla la connessione e riprova.',
        );
      },
    );
    return () => ctrl.abort();
  }, [needsPlaylist, wanted, prepTry]);

  const beginRound = (base: Save, index: number) => {
    const round = base.rounds[index];
    if (!round) return;
    // play() va chiamato subito, dentro il gesto dell'utente (regole di autoplay di Safari/TV).
    const audio = (audioRef.current ??= new Audio());
    audio.src = round.track.previewUrl;
    audio.play().then(
      () => setAudioFailed(false),
      () => setAudioFailed(true),
    );
    setElapsed(0);
    setError(null);
    setSave({ ...base, index, phase: 'question' });
    startQuestion(base.code, index, base.total, round.options, ROUND_MS).catch(() =>
      setError('Connessione persa: non riesco ad aggiornare la stanza.'),
    );
  };

  const reveal = useCallback(async () => {
    const { save: s, players: p, answers: a, state: st, offset: off } = live.current;
    if (!s || s.phase !== 'question') return;
    const id = `r${s.index}`;
    if (revealedRef.current === `${s.code}/${id}`) return;
    revealedRef.current = `${s.code}/${id}`;
    const round = s.rounds[s.index];
    if (!round) return;
    const startedAt = st?.roundId === id && st.startedAt ? st.startedAt : Date.now() + off;
    const scores = scoreRound(s.scores, Object.keys(p), a, round.correct, startedAt);
    setSave({ ...s, phase: 'reveal', scores });
    try {
      await publishReveal(
        s.code,
        s.index,
        s.total,
        round.options,
        { correct: round.correct, title: round.track.title, artist: round.track.artist, artwork: round.track.artwork || undefined },
        scores,
      );
    } catch {
      setError('Connessione persa: non riesco ad aggiornare la stanza.');
    }
  }, []);

  // Timer del round.
  const asking = save?.phase === 'question';
  useEffect(() => {
    if (!asking || !roundId) return;
    const timer = setInterval(() => {
      const { state: st, offset: off } = live.current;
      if (st?.phase !== 'question' || st.roundId !== roundId || !st.startedAt) return;
      const ms = Date.now() + off - st.startedAt;
      setElapsed(ms);
      if (ms >= ROUND_MS) void reveal();
    }, 200);
    return () => clearInterval(timer);
  }, [asking, roundId, reveal]);

  // Se hanno risposto tutti non serve aspettare la fine del tempo.
  const playerIds = Object.keys(players ?? {});
  const answered = playerIds.filter((id) => answers?.[id]).length;
  const everyone = asking && playerIds.length > 0 && answered >= playerIds.length;
  useEffect(() => {
    if (!everyone) return;
    const timer = setTimeout(() => void reveal(), 800);
    return () => clearTimeout(timer);
  }, [everyone, reveal]);

  useEffect(() => () => audioRef.current?.pause(), []);

  const create = async () => {
    if (!uid) return;
    setBusy(true);
    setError(null);
    try {
      const newCode = await createRoom(uid, rounds);
      setSave({ code: newCode, total: rounds, rounds: [], index: 0, phase: 'lobby', scores: {} });
    } catch {
      setError('Non riesco a creare la stanza. Riprova tra poco.');
    } finally {
      setBusy(false);
    }
  };

  const next = () => {
    if (!save) return;
    if (save.index + 1 < save.rounds.length) {
      beginRound(save, save.index + 1);
      return;
    }
    audioRef.current?.pause();
    setSave({ ...save, phase: 'final' });
    publishFinal(save.code, save.index, save.total).catch(() => setError('Connessione persa: non riesco ad aggiornare la stanza.'));
  };

  const again = () => {
    if (!save) return;
    audioRef.current?.pause();
    revealedRef.current = null;
    setSave({ ...save, rounds: [], total: rounds, index: 0, phase: 'lobby', scores: {} });
    resetRoom(save.code, rounds).catch(() => setError('Connessione persa: non riesco ad aggiornare la stanza.'));
  };

  const close = () => {
    if (!window.confirm('Chiudere la stanza? La partita finirà per tutti.')) return;
    if (save) closeRoom(save.code).catch(() => undefined);
    audioRef.current?.pause();
    remove(SAVE_KEY);
    setSave(null);
    navigate('/party');
  };

  if (!booted) return <p className="m-6 text-center">Mi collego…</p>;

  if (!save) {
    return (
      <Screen>
        <h1 className="text-center text-3xl font-extrabold">Ospita una partita</h1>
        <p className="mt-2 text-center text-line">
          Questo dispositivo sarà lo schermo condiviso: farà ascoltare le canzoni e mostrerà la classifica.
        </p>
        <fieldset className="mt-8">
          <legend className="mb-3 text-center text-sm font-semibold tracking-widest text-line uppercase">Quante canzoni?</legend>
          <div className="flex justify-center gap-3">
            {ROUND_CHOICES.map((n) => (
              <button
                key={n}
                type="button"
                aria-pressed={n === rounds}
                onClick={() => setRounds(n)}
                className={`h-16 w-16 cursor-pointer rounded-2xl text-2xl font-black ${n === rounds ? 'bg-brand ring-2 ring-white' : 'bg-surface'}`}
              >
                {n}
              </button>
            ))}
          </div>
        </fieldset>
        <div className="mt-8 flex flex-col gap-4">
          {error && <Notice>{error}</Notice>}
          <button type="button" className="btn btn-brand py-4! text-lg!" onClick={create} disabled={busy || !uid} autoFocus>
            {busy ? 'Creo la stanza…' : 'Crea la stanza'}
          </button>
        </div>
      </Screen>
    );
  }

  const rows = ranking(players ?? {}, save.scores);
  const round = save.rounds[save.index];
  const left = Math.max(0, 1 - elapsed / ROUND_MS);

  return (
    <div className="flex min-h-full flex-col p-[4vmin]">
      <header className="mb-4 flex items-center gap-4">
        <img src="/IndovinoConUna_White.svg" alt="L'Indovino con Una!" width="200" height="44" className="h-10 w-auto" />
        <span className="flex-1" />
        {save.phase !== 'lobby' && (
          <span className="rounded-full bg-surface px-4 py-1 text-lg font-bold tracking-widest">
            {location.host}/party · <span className="text-brand-light">{save.code}</span>
          </span>
        )}
        <button type="button" className="icon-btn" aria-label="Schermo intero" onClick={toggleFullscreen}>
          <ExpandIcon />
        </button>
        <button type="button" className="icon-btn" aria-label="Chiudi la stanza" onClick={close}>
          <CloseIcon />
        </button>
      </header>

      {error && (
        <div className="mb-4 flex items-center justify-center gap-4">
          <Notice>{error}</Notice>
          {needsPlaylist && (
            <button
              type="button"
              className="btn btn-muted"
              onClick={() => {
                setError(null);
                setPrepTry((n) => n + 1);
              }}
            >
              Riprova
            </button>
          )}
        </div>
      )}

      {save.phase === 'lobby' && (
        <Lobby
          code={save.code}
          players={rows}
          ready={save.rounds.length > 0}
          status={status}
          onStart={() => beginRound(save, 0)}
          onKick={(id) => void kickPlayer(save.code, id).catch(() => undefined)}
        />
      )}

      {save.phase === 'question' && round && (
        <div className="flex flex-grow flex-col gap-6">
          <div className="flex items-end justify-between">
            <h2 className="text-4xl font-extrabold">
              Canzone {save.index + 1} <span className="text-line">di {save.total}</span>
            </h2>
            <p className="text-2xl font-bold" aria-live="polite">
              {answered}/{playerIds.length} risposte
            </p>
          </div>
          <div className="flex flex-grow flex-col items-center justify-center gap-4">
            <Equalizer className="h-32 text-brand-light" />
            <p className="text-3xl font-bold">Che canzone è?</p>
            <p className="text-6xl font-black text-brand-light tabular-nums">{points(elapsed, 1)}</p>
            {audioFailed && (
              <Notice>
                L'audio non è partito.{' '}
                <button
                  type="button"
                  className="underline"
                  onClick={() =>
                    audioRef.current?.play().then(
                      () => setAudioFailed(false),
                      () => undefined,
                    )
                  }
                >
                  Tocca qui per riprovare
                </button>
              </Notice>
            )}
          </div>
          <div className="h-4 overflow-hidden rounded-full bg-mg" aria-hidden="true">
            <div className="h-full bg-brand-light transition-[width] duration-200 ease-linear" style={{ width: `${left * 100}%` }} />
          </div>
          <Options options={round.options} />
          <div className="flex justify-end">
            <button type="button" className="btn btn-muted" onClick={() => void reveal()}>
              Rivela subito
            </button>
          </div>
        </div>
      )}

      {save.phase === 'reveal' && round && (
        <div className="grid flex-grow items-start gap-8 md:grid-cols-2">
          <section className="flex flex-col gap-5">
            <div className="flex items-center gap-5">
              {round.track.artwork && (
                <img src={round.track.artwork} alt="" width="200" height="200" referrerPolicy="no-referrer" className="h-44 w-44 animate-pop rounded-2xl" />
              )}
              <div>
                <p className="text-lg text-line">
                  Canzone {save.index + 1} di {save.total}
                </p>
                <p className="text-4xl font-black">{round.track.title}</p>
                <p className="text-2xl text-line">{round.track.artist}</p>
              </div>
            </div>
            <Options options={round.options} correct={round.correct} />
          </section>
          <section className="flex flex-col gap-4">
            <h2 className="text-3xl font-extrabold">Classifica</h2>
            <Leaderboard rows={rows} showDelta />
            <button type="button" className="btn btn-brand self-end px-8! py-4! text-xl!" onClick={next} autoFocus>
              {save.index + 1 < save.rounds.length ? 'Prossima canzone' : 'Classifica finale'}
            </button>
          </section>
        </div>
      )}

      {save.phase === 'final' && (
        <div className="mx-auto flex w-full max-w-3xl flex-grow flex-col gap-6">
          <h2 className="text-center text-5xl font-black">🏆 Classifica finale</h2>
          {rows[0] && (
            <p className="animate-pop text-center text-3xl font-bold text-brand-light">
              Vince {rows[0].avatar} {rows[0].name}!
            </p>
          )}
          <Leaderboard rows={rows} showDelta={false} limit={10} />
          <div className="flex flex-wrap items-center justify-center gap-4">
            <span className="flex items-center gap-2">
              {ROUND_CHOICES.map((n) => (
                <button
                  key={n}
                  type="button"
                  aria-pressed={n === rounds}
                  aria-label={`${n} canzoni`}
                  onClick={() => setRounds(n)}
                  className={`h-12 w-12 cursor-pointer rounded-xl font-black ${n === rounds ? 'bg-brand ring-2 ring-white' : 'bg-surface'}`}
                >
                  {n}
                </button>
              ))}
            </span>
            <button type="button" className="btn btn-brand px-8! py-4! text-xl!" onClick={again} autoFocus>
              Gioca ancora
            </button>
            <button type="button" className="btn btn-muted py-4!" onClick={close}>
              Chiudi la stanza
            </button>
          </div>
        </div>
      )}
    </div>
  );
}
