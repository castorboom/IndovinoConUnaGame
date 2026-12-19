import { useCallback, useEffect, useRef, useState } from 'react';
import { buzz, START, TAP } from '../lib/haptics';
import { remove, writeJSON } from '../lib/storage';
import { isRecord } from '../lib/text';
import { useHostAudio } from './audio';
import { AUTOPLAY_SECONDS, saveAutoplay, useCountdown } from './autoplay';
import { HostFrame, useScreenAudioSetting } from './HostFrame';
import {
  isRound,
  parseAnswers,
  parsePlayers,
  parseScore,
  parseState,
  ranking,
  MIN_ROUNDS,
  ROUND_MS,
  scoreRound,
  toScreenPlayers,
  type Answer,
  type Phase,
  type Player,
  type RoomState,
  type Round,
  type Score,
  type ScreenSnapshot,
} from './logic';
import { musicFor, useMusic } from './music';
import { usePlaylist } from './playlist';
import { closeRoom, kickPlayer, publishFinal, publishReveal, resetRoom, sendAnswer, startQuestion, useRoomValue, useServerOffset } from './room';
import { RoundPicker } from './RoundPicker';
import { useScreenPublisher } from './screenLink';
import { ScreenView } from './ScreenView';
import { Notice } from './ui';
import { useWakeLock } from './useWakeLock';
import { recordStats } from '../lib/stats';
import { clampRounds, maxRounds, RematchTags, saveLastTags, useGameTags } from './TagPicker';

/** Stato della partita online: vive solo sul dispositivo dell'host (risposte esatte comprese). */
export interface OnlineSave {
  code: string;
  total: number;
  rounds: Round[];
  index: number;
  phase: Phase;
  scores: Record<string, Score>;
  /** true se anche l'host gioca da questo dispositivo. */
  plays: boolean;
  /** Tag scelti per la musica (almeno uno dei tag); vuoto o assente = tutto il catalogo. */
  tags?: string[];
  /** Dopo la rivelazione si va avanti da soli. */
  autoplay?: boolean;
}

export const ONLINE_KEY = 'icu:host:v1';

export function isOnlineSave(v: unknown): v is OnlineSave {
  return (
    isRecord(v) &&
    typeof v.code === 'string' &&
    typeof v.total === 'number' &&
    typeof v.index === 'number' &&
    typeof v.phase === 'string' &&
    typeof v.plays === 'boolean' &&
    (v.autoplay === undefined || typeof v.autoplay === 'boolean') &&
    (v.tags === undefined || (Array.isArray(v.tags) && v.tags.every((t) => typeof t === 'string'))) &&
    Array.isArray(v.rounds) &&
    v.rounds.every(isRound) &&
    isRecord(v.scores) &&
    Object.values(v.scores).every((s) => parseScore(s) !== null)
  );
}

const LOST = 'Connessione persa: non riesco ad aggiornare la stanza.';

export default function HostOnline({ uid, initial, onExit }: { uid: string; initial: OnlineSave; onExit: () => void }) {
  const [save, setSave] = useState(initial);
  const [error, setError] = useState<string | null>(null);
  const [rounds, setRounds] = useState<number>(initial.total);
  const { index: tagIndex } = useGameTags();
  const [nextTags, setNextTags] = useState<string[]>(initial.tags ?? []);
  const most = maxRounds(tagIndex, nextTags);
  const [sent, setSent] = useState<{ roundId: string; choice: number } | null>(null);
  const [screenAudio, setScreenAudio] = useScreenAudioSetting();
  const audio = useHostAudio(!screenAudio);
  const music = useMusic(screenAudio ? null : musicFor(save.phase));
  const revealedRef = useRef<string | null>(null);

  const { code } = save;
  const offset = useServerOffset();
  const players = useRoomValue(code, 'players', parsePlayers);
  const state = useRoomValue(code, 'state', parseState);
  const roundId = `r${save.index}`;
  const answers = useRoomValue(code, save.phase === 'question' ? `answers/${roundId}` : null, parseAnswers);

  // I callback asincroni leggono sempre i valori più recenti da qui.
  const live = useRef<{ save: OnlineSave; players: Record<string, Player>; answers: Record<string, Answer>; state: RoomState | null; offset: number }>({
    save,
    players: {},
    answers: {},
    state: null,
    offset: 0,
  });
  useEffect(() => {
    live.current = { save, players: players ?? {}, answers: answers ?? {}, state: state ?? null, offset };
  });

  useWakeLock(true);
  useEffect(() => writeJSON(ONLINE_KEY, save), [save]);

  const playlist = usePlaylist(save.phase === 'lobby' && save.rounds.length === 0, save.total, (list) =>
    setSave((s) => (s.phase === 'lobby' ? { ...s, rounds: list, total: list.length } : s)),
    save.tags ?? [],
  );

  const beginRound = (base: OnlineSave, index: number) => {
    const round = base.rounds[index];
    if (!round) return;
    // Va chiamato subito, dentro il gesto dell'utente (regole di autoplay di Safari/TV).
    audio.play(round.track.previewUrl, ROUND_MS / 1000);
    if (base.plays) buzz(START);
    setError(null);
    setSent(null);
    setSave({ ...base, index, phase: 'question' });
    startQuestion(base.code, index, base.total, round.options, ROUND_MS).catch(() => setError(LOST));
  };

  const reveal = useCallback(async () => {
    const { save: s, players: p, answers: a, state: st, offset: off } = live.current;
    if (s.phase !== 'question') return;
    const id = `r${s.index}`;
    if (revealedRef.current === id) return;
    revealedRef.current = id;
    const round = s.rounds[s.index];
    if (!round) return;
    const startedAt = st?.roundId === id && st.startedAt ? st.startedAt : Date.now() + off;
    const scores = scoreRound(s.scores, Object.keys(p), a, round.correct, startedAt);
    setSave({ ...s, phase: 'reveal', scores });
    const guessed = Object.keys(p).some((uid) => scores[uid]?.correct);
    recordStats(round.track.id, guessed ? ['pp', 'pg'] : ['pp']);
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
      setError(LOST);
    }
  }, []);

  // Timer del round, basato sull'orologio del server.
  const asking = save.phase === 'question';
  useEffect(() => {
    if (!asking) return;
    const timer = setInterval(() => {
      const { state: st, offset: off } = live.current;
      if (st?.phase !== 'question' || st.roundId !== roundId || !st.startedAt) return;
      if (Date.now() + off - st.startedAt >= ROUND_MS) void reveal();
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

  const next = () => {
    revealedRef.current = null;
    if (save.index + 1 < save.rounds.length) {
      beginRound(save, save.index + 1);
      return;
    }
    audio.stop();
    setSave({ ...save, phase: 'final' });
    publishFinal(save.code, save.index, save.total).catch(() => setError(LOST));
  };

  const countdown = useCountdown(save.autoplay && save.phase === 'reveal' ? roundId : null, next);
  const setAutoplay = (on: boolean) => {
    saveAutoplay(on);
    setSave((s) => ({ ...s, autoplay: on }));
  };

  const again = () => {
    audio.stop();
    revealedRef.current = null;
    const total = clampRounds(rounds, most);
    if (tagIndex.tags.length) saveLastTags(nextTags);
    setSave({ ...save, rounds: [], total, index: 0, phase: 'lobby', scores: {}, tags: nextTags });
    resetRoom(save.code, total).catch(() => setError(LOST));
  };

  const close = () => {
    if (!window.confirm('Chiudere la stanza? La partita finirà per tutti.')) return;
    closeRoom(save.code).catch(() => undefined);
    audio.stop();
    remove(ONLINE_KEY);
    onExit();
  };

  const round = save.rounds[save.index];
  const rows = ranking(players ?? {}, save.scores);
  const snap: ScreenSnapshot = {
    mode: 'online',
    phase: save.phase,
    code,
    round: save.index,
    total: save.total,
    players: toScreenPlayers(rows),
    screenAudio,
  };
  if (round && (save.phase === 'question' || save.phase === 'reveal')) snap.options = round.options;
  if (save.phase === 'question') snap.answered = answered;
  if (round && save.phase === 'reveal') {
    snap.reveal = { correct: round.correct, title: round.track.title, artist: round.track.artist, artwork: round.track.artwork || undefined };
  }
  if (audio.state) snap.audio = audio.state;
  const link = useScreenPublisher(snap, code);

  // L'host che gioca risponde come tutti: finché non si rivela non vede la soluzione.
  const mine = sent && sent.roundId === roundId ? sent.choice : (answers?.[uid]?.choice ?? null);
  const pick =
    save.plays && asking && mine === null
      ? (choice: number) => {
          buzz(TAP);
          setSent({ roundId, choice });
          sendAnswer(code, roundId, uid, choice).catch(() => undefined);
        }
      : undefined;

  const big = 'btn btn-brand px-8! py-4! text-xl!';
  return (
    <HostFrame snap={snap} wide projector={{ link, code, screenAudio, setScreenAudio, airplay: audio.airplay }} music={music} onClose={close}>
      {(error ?? playlist.error) && (
        <div className="mb-4 flex items-center justify-center gap-4">
          <Notice>{error ?? playlist.error}</Notice>
          {playlist.error && (
            <button type="button" className="btn btn-muted" onClick={playlist.retry}>
              Riprova
            </button>
          )}
        </div>
      )}

      <ScreenView
        snap={snap}
        onKick={save.phase === 'lobby' ? (id) => void kickPlayer(code, id).catch(() => undefined) : undefined}
        onPick={pick}
        picked={save.plays ? mine : undefined}
      />

      <div className="mt-6 flex flex-wrap items-center justify-end gap-4">
        {save.phase === 'lobby' && (
          <>
            {playlist.progress && (
              <span className="text-line" role="status">
                {playlist.progress}
              </span>
            )}
            <button type="button" className={big} disabled={!save.rounds.length || !playerIds.length} onClick={() => beginRound(save, 0)} autoFocus>
              Inizia la partita
            </button>
          </>
        )}
        {save.phase === 'question' && (
          <>
            {audio.failed && (
              <Notice>
                L'audio non è partito.{' '}
                <button type="button" className="underline" onClick={audio.retry}>
                  Tocca qui per riprovare
                </button>
              </Notice>
            )}
            <button type="button" className="btn btn-muted" onClick={() => void reveal()}>
              Rivela subito
            </button>
          </>
        )}
        {save.phase === 'reveal' && (
          <>
            <button type="button" className="btn btn-muted" onClick={() => setAutoplay(!save.autoplay)}>
              {save.autoplay ? 'Ferma autoplay' : 'Attiva autoplay'}
            </button>
            <button type="button" className={big} onClick={next} autoFocus>
              {save.index + 1 < save.rounds.length ? 'Prossima canzone' : 'Classifica finale'}
              {countdown !== null && <span className="tabular-nums"> · {countdown}</span>}
            </button>
          </>
        )}
        {save.phase === 'final' && (
          <>
            <RematchTags index={tagIndex} selected={nextTags} onChange={setNextTags} />
            <RoundPicker small value={clampRounds(rounds, most)} max={most} onChange={setRounds} />
            <label className="flex cursor-pointer items-center justify-center gap-3">
              <input type="checkbox" className="h-5 w-5 accent-brand" checked={save.autoplay === true} onChange={(e) => setAutoplay(e.target.checked)} />
              Autoplay: dopo {AUTOPLAY_SECONDS} secondi parte la canzone successiva
            </label>
            <button type="button" className={big} onClick={again} disabled={most < MIN_ROUNDS} autoFocus>
              Gioca ancora
            </button>
            <button type="button" className="btn btn-muted py-4!" onClick={close}>
              Chiudi la stanza
            </button>
          </>
        )}
      </div>
    </HostFrame>
  );
}
