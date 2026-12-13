import QRCode from 'qrcode';
import { useEffect, useState, type ReactNode } from 'react';
import { CloseIcon } from '../components/icons';
import { useElapsed } from './audio';
import { points, ROUND_MS, stepPoints, stepSeconds, STEPS, type ScreenPlayer, type ScreenSnapshot } from './logic';
import { Equalizer, LETTERS, OPTION_COLORS } from './ui';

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

function useQr(text: string | null): string | null {
  const [qr, setQr] = useState<{ text: string; url: string } | null>(null);
  useEffect(() => {
    if (!text) return;
    let alive = true;
    QRCode.toDataURL(text, { margin: 1, width: 640, errorCorrectionLevel: 'M' }).then(
      (url) => alive && setQr({ text, url }),
      () => undefined,
    );
    return () => {
      alive = false;
    };
  }, [text]);
  return qr && qr.text === text ? qr.url : null;
}

export function Leaderboard({ rows, showDelta, limit = 8 }: { rows: ScreenPlayer[]; showDelta: boolean; limit?: number }) {
  return (
    <ol className="space-y-2" aria-label="Classifica">
      {rows.slice(0, limit).map((r) => (
        <li key={r.id} className="flex items-center gap-3 rounded-xl bg-surface px-4 py-2 text-xl">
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

function Options({
  options,
  correct,
  picked,
  onPick,
}: {
  options: string[];
  correct?: number;
  picked?: number | null;
  onPick?: (index: number) => void;
}) {
  return (
    // Sempre 2×2: su TV le 4 risposte devono stare tutte nello schermo.
    <ul className="grid grid-cols-2 gap-[1.5vmin]">
      {options.map((label, i) => {
        const body = (
          <>
            <span className="flex size-[2em] flex-none items-center justify-center rounded-xl bg-black/25 font-black">{LETTERS[i]}</span>
            <span className="line-clamp-2 min-w-0 flex-1 leading-tight [overflow-wrap:anywhere]" title={label}>
              {label}
            </span>
            {correct === i && <span className="flex-none text-[1.4em]">✓</span>}
            {correct === undefined && picked === i && <span className="flex-none text-sm">la tua risposta</span>}
          </>
        );
        const look = `flex h-full min-h-[3.5em] w-full items-center gap-3 rounded-2xl px-[1.6vmin] py-[1.2vmin] text-left text-xl font-bold transition ${OPTION_COLORS[i] ?? ''} ${
          (correct !== undefined && correct !== i) || (correct === undefined && picked != null && picked !== i) ? 'opacity-25' : ''
        } ${correct === i || (correct === undefined && picked === i) ? 'ring-4 ring-white' : ''}`;
        return (
          <li key={i}>
            {onPick ? (
              <button type="button" className={`${look} cursor-pointer active:scale-95`} onClick={() => onPick(i)}>
                {body}
              </button>
            ) : (
              <div className={look}>{body}</div>
            )}
          </li>
        );
      })}
    </ul>
  );
}

function Players({ players, onKick }: { players: ScreenPlayer[]; onKick?: (id: string) => void }) {
  return (
    <ul className="mt-4 flex flex-grow flex-wrap content-start gap-3" aria-live="polite">
      {players.map((p) => (
        <li key={p.id} className={`flex animate-pop items-center gap-2 rounded-full bg-surface py-2 pl-4 text-xl font-bold ${onKick ? 'pr-2' : 'pr-5'}`}>
          <span className="text-2xl">{p.avatar}</span>
          {p.name}
          {onKick && (
            <button type="button" className="icon-btn text-line!" aria-label={`Rimuovi ${p.name}`} onClick={() => onKick(p.id)}>
              <CloseIcon width="18" height="18" />
            </button>
          )}
        </li>
      ))}
      {!players.length && <li className="text-xl text-line">In attesa dei giocatori…</li>}
    </ul>
  );
}

function StepBar({ step, elapsed }: { step: number; elapsed: number }) {
  const total = STEPS[STEPS.length - 1] ?? 30;
  const unlocked = stepSeconds(step);
  return (
    <div className="relative h-5 w-full overflow-hidden rounded-full bg-surface" aria-hidden="true">
      <div className="absolute h-full bg-mg" style={{ width: `${(unlocked / total) * 100}%` }} />
      <div className="absolute h-full bg-brand-light" style={{ width: `${(Math.min(elapsed, unlocked) / total) * 100}%` }} />
      {STEPS.map((s) => (
        <div key={s} className="absolute h-full w-0.5 bg-bg" style={{ left: `${(s / total) * 100}%` }} />
      ))}
    </div>
  );
}

export interface ScreenViewProps {
  snap: ScreenSnapshot;
  /** Solo sulla Regia online: rimuovere un giocatore dalla sala d'attesa. */
  onKick?: (id: string) => void;
  /** Solo sulla Regia online, se anche l'host gioca. */
  onPick?: (index: number) => void;
  picked?: number | null;
}

/** Ciò che vede il pubblico: usato dallo Schermo proiettato e dalla Regia online. */
export function ScreenView({ snap, onKick, onPick, picked }: ScreenViewProps) {
  useTvScale();
  const elapsed = useElapsed(snap.audio);
  const playing = snap.audio?.playing === true;
  const joinUrl = snap.code ? `${location.origin}/party/play/${snap.code}` : null;
  const qr = useQr(snap.mode === 'online' && snap.phase === 'lobby' ? joinUrl : null);
  const heading = (
    <h2 className="text-4xl font-extrabold">
      Canzone {snap.round + 1} <span className="text-line">di {snap.total}</span>
    </h2>
  );

  if (snap.phase === 'lobby' && snap.mode === 'online') {
    return (
      <div className="grid flex-grow items-center gap-8 landscape:grid-cols-[auto_1fr]">
        <section className="flex flex-col items-center text-center">
          <p className="text-xl text-line">Inquadra il QR oppure vai su</p>
          <p className="text-2xl font-bold">{location.host}/party</p>
          {qr && <img src={qr} alt="Codice QR per entrare nella stanza" width="320" height="320" className="mt-4 h-64 w-64 rounded-2xl bg-white p-2" />}
          <p className="mt-4 text-xl text-line">e inserisci il codice</p>
          <p className="text-7xl font-black tracking-[0.25em] text-brand-light" data-testid="room-code">
            {snap.code}
          </p>
        </section>
        <section className="flex h-full flex-col">
          <h2 className="text-3xl font-extrabold">
            Giocatori <span className="text-line">({snap.players.length})</span>
          </h2>
          <Players players={snap.players} onKick={onKick} />
        </section>
      </div>
    );
  }

  if (snap.phase === 'lobby') {
    return (
      <div className="flex flex-grow flex-col items-center justify-center gap-6 text-center">
        <h2 className="text-6xl font-black">Pronti a indovinare?</h2>
        <p className="max-w-3xl text-2xl text-line">
          Ascoltate il frammento e dite il titolo ad alta voce: prima indovinate, più punti fate. A ogni tentativo il
          brano si allunga.
        </p>
        <div className="flex justify-center">
          <Players players={snap.players} />
        </div>
      </div>
    );
  }

  if (snap.phase === 'question' && snap.mode === 'online') {
    const left = snap.audio ? Math.max(0, 1 - (elapsed * 1000) / ROUND_MS) : 1;
    return (
      <div className="flex flex-grow flex-col gap-6">
        <div className="flex items-end justify-between">
          {heading}
          <p className="text-2xl font-bold" aria-live="polite">
            {snap.answered ?? 0}/{snap.players.length} risposte
          </p>
        </div>
        <div className="flex min-h-0 flex-grow flex-col items-center justify-center gap-[1.5vmin]">
          <Equalizer className="h-[12vmin] text-brand-light" />
          <p className="text-3xl font-bold">Che canzone è?</p>
          <p className="text-5xl font-black text-brand-light tabular-nums">{points(elapsed * 1000, 1)}</p>
        </div>
        <div className="h-4 overflow-hidden rounded-full bg-mg" aria-hidden="true">
          <div className="h-full bg-brand-light transition-[width] duration-200 ease-linear" style={{ width: `${left * 100}%` }} />
        </div>
        {snap.options && <Options options={snap.options} picked={picked} onPick={onPick} />}
      </div>
    );
  }

  if (snap.phase === 'question') {
    const step = snap.step ?? 0;
    return (
      <div className="grid flex-grow items-start gap-8 landscape:grid-cols-[3fr_2fr]">
        <section className="flex h-full flex-col gap-6">
          {heading}
          <div className="flex flex-grow flex-col items-center justify-center gap-4 text-center">
            {playing ? (
              <Equalizer className="h-32 text-brand-light" />
            ) : (
              <p className="flex h-32 items-center text-8xl" aria-hidden="true">
                🤔
              </p>
            )}
            <p className="text-3xl font-bold">{playing ? 'In ascolto…' : 'Che canzone è?'}</p>
            <p className="text-2xl text-line">
              Ascolto {step + 1} di {STEPS.length} · {stepSeconds(step)} {stepSeconds(step) === 1 ? 'secondo' : 'secondi'}
            </p>
            <p className="text-5xl font-black text-brand-light">
              Vale {stepPoints(step)} {stepPoints(step) === 1 ? 'punto' : 'punti'}
            </p>
          </div>
          <StepBar step={step} elapsed={elapsed} />
        </section>
        <section className="flex flex-col gap-4">
          <h2 className="text-3xl font-extrabold">Classifica</h2>
          <Leaderboard rows={snap.players} showDelta={false} />
        </section>
      </div>
    );
  }

  if (snap.phase === 'reveal' && snap.reveal) {
    const r = snap.reveal;
    return (
      <div className="grid flex-grow items-start gap-8 landscape:grid-cols-2">
        <section className="flex flex-col gap-5">
          <div className="flex items-center gap-5">
            {r.artwork && <img src={r.artwork} alt="" width="200" height="200" referrerPolicy="no-referrer" className="h-44 w-44 animate-pop rounded-2xl" />}
            <div>
              <p className="text-lg text-line">
                Canzone {snap.round + 1} di {snap.total}
              </p>
              <p className="text-4xl font-black">{r.title}</p>
              <p className="text-2xl text-line">{r.artist}</p>
            </div>
          </div>
          {snap.mode === 'online' && snap.options && <Options options={snap.options} correct={r.correct} />}
          {snap.mode === 'offline' && (
            <p className="animate-pop text-3xl font-bold text-brand-light">
              {r.winner ? `🎉 Indovinata da ${r.winner}!` : 'Nessuno l’ha indovinata 😅'}
            </p>
          )}
        </section>
        <section className="flex flex-col gap-4">
          <h2 className="text-3xl font-extrabold">Classifica</h2>
          <Leaderboard rows={snap.players} showDelta />
        </section>
      </div>
    );
  }

  if (snap.phase === 'final') {
    const winner = snap.players[0];
    return (
      <div className="mx-auto flex w-full max-w-3xl flex-grow flex-col gap-6">
        <h2 className="text-center text-5xl font-black">🏆 Classifica finale</h2>
        {winner && (
          <p className="animate-pop text-center text-3xl font-bold text-brand-light">
            Vince {winner.avatar} {winner.name}!
          </p>
        )}
        <Leaderboard rows={snap.players} showDelta={false} limit={10} />
      </div>
    );
  }

  return <p className="m-auto text-2xl text-line">In attesa…</p>;
}

export function ScreenHeader({ snap, children }: { snap: ScreenSnapshot | null; children?: ReactNode }) {
  return (
    <header className="mb-4 flex items-center gap-4">
      <img src="/IndovinoConUna_White.svg" alt="L'Indovino con Una!" width="200" height="44" className="h-10 w-auto" />
      <span className="flex-1" />
      {snap?.mode === 'online' && snap.code && snap.phase !== 'lobby' && (
        <span className="rounded-full bg-surface px-4 py-1 text-lg font-bold tracking-widest">
          {location.host}/party · <span className="text-brand-light">{snap.code}</span>
        </span>
      )}
      {children}
    </header>
  );
}
