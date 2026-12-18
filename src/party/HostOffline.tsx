import { useEffect, useState, type FormEvent } from 'react';
import { PlayIcon, StopIcon } from '../components/icons';
import { remove, writeJSON } from '../lib/storage';
import { isRecord } from '../lib/text';
import { useElapsed, useHostAudio } from './audio';
import { HostFrame, useScreenAudioSetting } from './HostFrame';
import {
  AVATARS,
  cleanName,
  isRound,
  ROUND_CHOICES,
  stepPoints,
  stepSeconds,
  STEPS,
  type Phase,
  type Round,
  type ScreenPlayer,
  type ScreenSnapshot,
} from './logic';
import { usePlaylist } from './playlist';
import { closeRoom, createRoom, signIn } from './room';
import { useScreenPublisher } from './screenLink';
import { Leaderboard } from './ScreenView';
import { Notice } from './ui';
import { useWakeLock } from './useWakeLock';
import { recordStats } from '../lib/stats';
import { allowedRounds, RematchTags, saveLastTags, useGameTags } from './TagPicker';

export interface OfflinePlayer {
  id: string;
  name: string;
  avatar: string;
  score: number;
  delta: number;
}

/** Partita «in presenza»: tutto resta su questo dispositivo, il presentatore assegna i punti. */
export interface OfflineSave {
  total: number;
  rounds: Round[];
  index: number;
  phase: Phase;
  /** Quanti secondi di brano sono sbloccati (indice in STEPS). */
  step: number;
  players: OfflinePlayer[];
  /** Chi ha indovinato il round appena rivelato. */
  winner: string | null;
  /** Codice della stanza, solo se è stato collegato uno Schermo remoto. */
  code: string | null;
  /** Tag scelti per la musica (almeno uno dei tag); vuoto o assente = tutto il catalogo. */
  tags?: string[];
}

export const OFFLINE_KEY = 'icu:presenter:v1';
export const MAX_OFFLINE_PLAYERS = 12;

function isOfflinePlayer(v: unknown): v is OfflinePlayer {
  return isRecord(v) && typeof v.id === 'string' && typeof v.name === 'string' && typeof v.avatar === 'string' && typeof v.score === 'number' && typeof v.delta === 'number';
}

export function isOfflineSave(v: unknown): v is OfflineSave {
  return (
    isRecord(v) &&
    typeof v.total === 'number' &&
    typeof v.index === 'number' &&
    typeof v.step === 'number' &&
    typeof v.phase === 'string' &&
    Array.isArray(v.rounds) &&
    v.rounds.every(isRound) &&
    Array.isArray(v.players) &&
    v.players.every(isOfflinePlayer) &&
    (v.winner === null || typeof v.winner === 'string') &&
    (v.code === null || typeof v.code === 'string') &&
    (v.tags === undefined || (Array.isArray(v.tags) && v.tags.every((t) => typeof t === 'string')))
  );
}

export function newOfflinePlayer(name: string, taken: readonly OfflinePlayer[]): OfflinePlayer {
  const free = AVATARS.filter((a) => !taken.some((p) => p.avatar === a));
  const pool = free.length ? free : AVATARS;
  return {
    id: crypto.randomUUID(),
    name,
    avatar: pool[Math.floor(Math.random() * pool.length)] ?? '🎤',
    score: 0,
    delta: 0,
  };
}

export function offlineRanking(players: readonly OfflinePlayer[]): ScreenPlayer[] {
  const sorted = [...players].sort((a, b) => b.score - a.score);
  return sorted.map((p) => ({ ...p, streak: 0, position: sorted.findIndex((q) => q.score === p.score) + 1 }));
}

export function PlayerEditor({ players, onChange }: { players: OfflinePlayer[]; onChange: (players: OfflinePlayer[]) => void }) {
  const [name, setName] = useState('');
  const clean = cleanName(name);
  const add = (e: FormEvent) => {
    e.preventDefault();
    if (!clean || players.length >= MAX_OFFLINE_PLAYERS) return;
    onChange([...players, newOfflinePlayer(clean, players)]);
    setName('');
  };
  return (
    <div className="space-y-3">
      <form onSubmit={add} className="flex gap-2">
        <input
          value={name}
          onChange={(e) => setName(e.target.value.slice(0, 16))}
          maxLength={16}
          placeholder="Nome del giocatore o della squadra"
          aria-label="Nome del giocatore o della squadra"
          autoComplete="off"
          className="min-w-0 flex-1 rounded-xl border border-edge-strong bg-surface px-4 py-3 text-lg"
        />
        <button type="submit" className="btn btn-muted" disabled={!clean || players.length >= MAX_OFFLINE_PLAYERS}>
          Aggiungi
        </button>
      </form>
      <ul className="flex flex-wrap gap-2" aria-label="Giocatori">
        {players.map((p) => (
          <li key={p.id} className="flex items-center gap-2 rounded-full bg-surface py-1 pr-1 pl-3 font-bold">
            <span>{p.avatar}</span>
            {p.name}
            <button
              type="button"
              className="icon-btn text-line!"
              aria-label={`Rimuovi ${p.name}`}
              onClick={() => onChange(players.filter((q) => q.id !== p.id))}
            >
              ✕
            </button>
          </li>
        ))}
        {!players.length && <li className="text-line">Aggiungi almeno un giocatore o una squadra.</li>}
      </ul>
    </div>
  );
}

export default function HostOffline({ initial, onExit }: { initial: OfflineSave; onExit: () => void }) {
  const [save, setSave] = useState(initial);
  const [rounds, setRounds] = useState<number>(initial.total);
  const { index: tagIndex } = useGameTags();
  const [nextTags, setNextTags] = useState<string[]>(initial.tags ?? []);
  const nextAllowed = allowedRounds(tagIndex, nextTags);
  const [showAnswer, setShowAnswer] = useState(false);
  const [screenAudio, setScreenAudio] = useScreenAudioSetting();
  const audio = useHostAudio(!screenAudio);
  const elapsed = useElapsed(audio.state);

  useWakeLock(true);
  useEffect(() => writeJSON(OFFLINE_KEY, save), [save]);

  const playlist = usePlaylist(save.phase === 'lobby' && save.rounds.length === 0, save.total, (list) =>
    setSave((s) => (s.phase === 'lobby' ? { ...s, rounds: list, total: list.length } : s)),
    save.tags ?? [],
  );

  const round = save.rounds[save.index];
  const track = round?.track;
  const playing = audio.state?.playing === true;
  const rows = offlineRanking(save.players);
  const winner = save.players.find((p) => p.id === save.winner);

  // Il brano viene precaricato: così anche l'ascolto da 1 secondo parte subito.
  const src = save.phase === 'question' ? track?.previewUrl : undefined;
  const { preload } = audio;
  useEffect(() => {
    if (src) preload(src);
  }, [src, preload]);

  const snap: ScreenSnapshot = {
    mode: 'offline',
    phase: save.phase,
    round: save.index,
    total: save.total,
    players: rows,
    step: save.step,
    screenAudio,
  };
  if (save.code) snap.code = save.code;
  if (track && save.phase === 'reveal') {
    snap.reveal = { correct: 0, title: track.title, artist: track.artist, artwork: track.artwork || undefined, winner: winner?.name };
  }
  if (audio.state) snap.audio = audio.state;
  const link = useScreenPublisher(snap, save.code);

  const start = () => {
    audio.stop();
    setShowAnswer(false);
    setSave({ ...save, index: 0, step: 0, phase: 'question', winner: null, players: save.players.map((p) => ({ ...p, score: 0, delta: 0 })) });
  };

  const listen = (step: number) => {
    if (!track) return;
    audio.play(track.previewUrl, stepSeconds(step));
    if (step !== save.step) setSave({ ...save, step });
  };

  const reveal = (winnerId: string | null) => {
    const played = save.rounds[save.index];
    if (played && save.phase === 'question') recordStats(played.track.id, winnerId ? ['pp', 'pg'] : ['pp']);
    if (!track) return;
    const gain = stepPoints(save.step);
    audio.play(track.previewUrl, 30); // dopo la rivelazione si ascolta tutto il pezzo
    setSave({
      ...save,
      phase: 'reveal',
      winner: winnerId,
      players: save.players.map((p) => (p.id === winnerId ? { ...p, score: p.score + gain, delta: gain } : { ...p, delta: 0 })),
    });
  };

  const next = () => {
    audio.stop();
    setShowAnswer(false);
    if (save.index + 1 < save.rounds.length) setSave({ ...save, index: save.index + 1, step: 0, phase: 'question', winner: null });
    else setSave({ ...save, phase: 'final' });
  };

  const adjust = (id: string, by: number) =>
    setSave({ ...save, players: save.players.map((p) => (p.id === id ? { ...p, score: Math.max(0, p.score + by) } : p)) });

  const again = () => {
    audio.stop();
    const total = nextAllowed.includes(rounds) ? rounds : (nextAllowed[nextAllowed.length - 1] ?? rounds);
    if (tagIndex.tags.length) saveLastTags(nextTags);
    setSave({
      ...save,
      rounds: [],
      total,
      index: 0,
      step: 0,
      phase: 'lobby',
      winner: null,
      tags: nextTags,
      players: save.players.map((p) => ({ ...p, score: 0, delta: 0 })),
    });
  };

  const close = () => {
    if (!window.confirm('Chiudere la partita? I punteggi andranno persi.')) return;
    if (save.code) closeRoom(save.code).catch(() => undefined);
    audio.stop();
    remove(OFFLINE_KEY);
    onExit();
  };

  const needCode = async () => {
    const uid = await signIn();
    const code = await createRoom(uid, Math.max(1, save.total));
    setSave((s) => ({ ...s, code }));
  };

  const seconds = stepSeconds(save.step);
  const lastStep = save.step >= STEPS.length - 1;
  const big = 'btn btn-brand w-full py-4! text-lg!';

  return (
    <HostFrame
      snap={snap}
      wide={false}
      projector={{ link, code: save.code, onNeedCode: needCode, screenAudio, setScreenAudio, airplay: audio.airplay }}
      onClose={close}
    >
      <p className="mb-4 rounded-lg bg-surface px-3 py-2 text-center text-sm text-line">
        Regia del presentatore · non mostrare questo schermo ai giocatori
      </p>

      {playlist.error && (
        <div className="mb-4 space-y-2">
          <Notice>{playlist.error}</Notice>
          <button type="button" className="btn btn-muted w-full" onClick={playlist.retry}>
            Riprova
          </button>
        </div>
      )}
      {audio.failed && (
        <div className="mb-4">
          <Notice>
            L'audio non è partito.{' '}
            <button type="button" className="underline" onClick={audio.retry}>
              Tocca qui per riprovare
            </button>
          </Notice>
        </div>
      )}

      {save.phase === 'lobby' && (
        <section className="space-y-5">
          <h2 className="text-2xl font-extrabold">Chi gioca?</h2>
          <PlayerEditor players={save.players} onChange={(players) => setSave({ ...save, players })} />
          <button type="button" className={big} disabled={!save.rounds.length || !save.players.length} onClick={start}>
            Inizia la partita
          </button>
          {playlist.progress && (
            <p className="text-center text-line" role="status">
              {playlist.progress}
            </p>
          )}
        </section>
      )}

      {(save.phase === 'question' || save.phase === 'reveal') && track && (
        <section className="space-y-5">
          <h2 className="label-caps text-line uppercase">
            Round {save.index + 1} / {save.total}
          </h2>

          <div className="rounded-lg border-2 border-dashed border-edge-strong bg-sunken p-4" data-testid="answer">
            <p className="label-caps text-line uppercase">Risposta esatta · nascosta al pubblico</p>
            {showAnswer || save.phase === 'reveal' ? (
              <div className="mt-1 flex items-center gap-3">
                {track.artwork && <img src={track.artwork} alt="" width="64" height="64" referrerPolicy="no-referrer" className="h-16 w-16 rounded-lg" />}
                <div className="min-w-0 flex-1">
                  <p className="text-xl font-black">{track.title}</p>
                  <p className="text-line">{track.artist}</p>
                </div>
                {save.phase === 'question' && (
                  <button type="button" className="text-sm text-line underline" onClick={() => setShowAnswer(false)}>
                    Nascondi
                  </button>
                )}
              </div>
            ) : (
              <button type="button" className="btn btn-muted mt-2 w-full" onClick={() => setShowAnswer(true)}>
                Mostra la risposta
              </button>
            )}
          </div>

          {save.phase === 'question' && (
            <>
              <div className="space-y-3">
                <div className="flex items-center gap-3">
                  <button
                    type="button"
                    className="btn btn-brand flex-1 py-4! text-lg!"
                    onClick={() => (playing ? audio.stop() : listen(save.step))}
                  >
                    {playing ? <StopIcon /> : <PlayIcon />}
                    {playing ? 'Ferma' : `Fai ascoltare ${seconds} s`}
                  </button>
                  <button type="button" className="btn btn-muted py-4!" disabled={lastStep} onClick={() => listen(save.step + 1)}>
                    {lastStep ? 'Ultimo ascolto' : `Allunga a ${stepSeconds(save.step + 1)} s`}
                  </button>
                </div>
                <div className="h-2 overflow-hidden rounded-full bg-mg" aria-hidden="true">
                  <div className="h-full origin-left bg-brand-light will-change-transform" style={{ transform: `scaleX(${Math.min(elapsed / seconds, 1)})` }} />
                </div>
                <p className="text-center text-sm text-line">
                  Ascolto {save.step + 1} di {STEPS.length} · chi indovina ora guadagna <b className="text-fg">{stepPoints(save.step)}</b>{' '}
                  {stepPoints(save.step) === 1 ? 'punto' : 'punti'}
                </p>
              </div>

              <div>
                <h3 className="mb-2 font-bold">Chi ha indovinato?</h3>
                <div className="grid grid-cols-2 gap-2">
                  {save.players.map((p) => (
                    <button key={p.id} type="button" className="btn btn-positive justify-start! normal-case!" onClick={() => reveal(p.id)}>
                      <span className="text-xl">{p.avatar}</span>
                      <span className="truncate">{p.name}</span>
                      <span className="ml-auto">+{stepPoints(save.step)}</span>
                    </button>
                  ))}
                </div>
                <button type="button" className="btn btn-muted mt-2 w-full" onClick={() => reveal(null)}>
                  Nessuno: rivela la canzone
                </button>
              </div>
            </>
          )}

          {save.phase === 'reveal' && (
            <>
              <p className="text-center text-xl font-bold text-brand-light">
                {winner ? `Indovinata da ${winner.avatar} ${winner.name} (+${winner.delta})` : 'Nessuno l’ha indovinata'}
              </p>
              <button type="button" className={big} onClick={next}>
                {save.index + 1 < save.rounds.length ? 'Prossima canzone' : 'Classifica finale'}
              </button>
            </>
          )}

          <div>
            <h3 className="mb-2 font-bold">Punteggi</h3>
            <ul className="space-y-2">
              {rows.map((p) => (
                <li key={p.id} className="flex items-center gap-2 rounded-xl bg-surface px-3 py-2">
                  <span className="text-xl">{p.avatar}</span>
                  <span className="min-w-0 flex-1 truncate font-bold">{p.name}</span>
                  <button type="button" className="h-9 w-9 cursor-pointer rounded-lg bg-mg font-black" aria-label={`Togli un punto a ${p.name}`} onClick={() => adjust(p.id, -1)}>
                    −
                  </button>
                  <span className="w-10 text-center text-lg font-black tabular-nums" data-testid={`score-${p.name}`}>
                    {p.score}
                  </span>
                  <button type="button" className="h-9 w-9 cursor-pointer rounded-lg bg-mg font-black" aria-label={`Aggiungi un punto a ${p.name}`} onClick={() => adjust(p.id, 1)}>
                    +
                  </button>
                </li>
              ))}
            </ul>
          </div>
        </section>
      )}

      {save.phase === 'final' && (
        <section className="space-y-5">
          <h2 className="ind-anim-stamp text-center text-3xl font-extrabold">Classifica finale</h2>
          <Leaderboard rows={rows} showDelta={false} limit={MAX_OFFLINE_PLAYERS} />
          <RematchTags index={tagIndex} selected={nextTags} onChange={setNextTags} />
          <fieldset className="flex items-center justify-center gap-2">
            <legend className="sr-only">Quante canzoni?</legend>
            {ROUND_CHOICES.map((n) => (
              <button
                key={n}
                type="button"
                aria-pressed={n === rounds}
                aria-label={`${n} canzoni`}
                disabled={!nextAllowed.includes(n)}
                onClick={() => setRounds(n)}
                className={`h-12 w-12 cursor-pointer rounded-xl font-black disabled:cursor-not-allowed disabled:opacity-35 ${n === rounds ? 'bg-acqua text-on-acqua ring-2 ring-ink' : 'bg-surface'}`}
              >
                {n}
              </button>
            ))}
          </fieldset>
          <button type="button" className={big} onClick={again} disabled={tagIndex.tags.length > 0 && !nextAllowed.length}>
            Gioca ancora
          </button>
          <button type="button" className="btn btn-muted w-full" onClick={close}>
            Chiudi la partita
          </button>
        </section>
      )}
    </HostFrame>
  );
}
