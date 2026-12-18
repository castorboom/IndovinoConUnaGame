import QRCode from 'qrcode';
import { useEffect, useState, type ReactNode } from 'react';
import { CloseIcon } from '../components/icons';
import { AnswerCard, Avatar, Confetti, Leaderboard as BoardList, Podium, RevealCard, stagger, Timer, type AnswerState } from '../design/game';
import { useElapsed } from './audio';
import { points, ROUND_MS, stepPoints, stepSeconds, STEPS, type ScreenPlayer, type ScreenSnapshot } from './logic';
import { Equalizer } from './ui';

/** Su TV il testo deve essere leggibile da lontano: scaliamo l'unità `rem`. */
function useTvScale(): void {
  useEffect(() => {
    const root = document.documentElement;
    // Molti browser TV si dichiarano 960×540: lì il minimo di 16px, pensato per i telefoni, ingrandiva tutto del 40%.
    const smallTv = matchMedia('(min-width: 900px) and (max-height: 620px)');
    const apply = () => {
      root.style.fontSize = `clamp(${smallTv.matches ? 10 : 16}px, 2.1vmin, 44px)`;
    };
    apply();
    smallTv.addEventListener('change', apply);
    return () => {
      smallTv.removeEventListener('change', apply);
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
  return <BoardList rows={rows} showDelta={showDelta} limit={limit} />;
}

/** Etichetta di stato in maiuscolo (ROUND, CLASSIFICA…), come `label-caps`. */
function Caps({ children, className = '' }: { children: ReactNode; className?: string }) {
  return <h2 className={`font-display text-[1rem] font-bold tracking-[0.08em] text-line uppercase ${className}`}>{children}</h2>;
}

function Options({
  options,
  correct,
  picked,
  onPick,
  dealKey,
}: {
  options: string[];
  correct?: number;
  picked?: number | null;
  onPick?: (index: number) => void;
  /** Cambia a ogni round: le carte vengono distribuite di nuovo. */
  dealKey?: string;
}) {
  const stateOf = (i: number): AnswerState => {
    if (correct !== undefined) return correct === i ? 'correct' : 'dimmed';
    if (picked != null) return picked === i ? 'selected' : 'dimmed';
    return 'idle';
  };
  return (
    // Sempre 2×2: su TV le 4 risposte devono stare tutte nello schermo.
    <ul key={dealKey} className={`grid grid-cols-2 gap-[1.5vmin] ${correct === undefined ? '' : 'tv-results'}`}>
      {options.map((label, i) => (
        <li key={i} className="flex">
          <AnswerCard
            index={i}
            label={label}
            state={stateOf(i)}
            deal={correct === undefined}
            badge={correct === i ? '✓ Giusta' : correct === undefined && picked === i ? 'La tua' : undefined}
            onClick={onPick && correct === undefined ? () => onPick(i) : undefined}
          />
        </li>
      ))}
    </ul>
  );
}

function Players({ players, onKick }: { players: ScreenPlayer[]; onKick?: (id: string) => void }) {
  return (
    <ul className="ind-lobby__grid mt-4 flex-grow content-start" aria-live="polite">
      {players.map((p, i) => (
        <li key={p.id} className={`ind-lobby__chip ind-anim-pop ${onKick ? 'pr-2!' : ''}`} style={stagger(Math.min(i, 6))}>
          <Avatar name={p.name} avatar={p.avatar} />
          {p.name}
          {onKick && (
            <button type="button" className="icon-btn text-line!" aria-label={`Rimuovi ${p.name}`} onClick={() => onKick(p.id)}>
              <CloseIcon width="18" height="18" />
            </button>
          )}
        </li>
      ))}
      {!players.length && (
        <li className="ind-lobby__wait">
          <Equalizer className="h-[1.2em] text-viola" />
          In attesa dei giocatori…
        </li>
      )}
    </ul>
  );
}

/** I sei ascolti della modalità in presenza: segmenti che si aprono e si riempiono. */
function StepBar({ step, elapsed }: { step: number; elapsed: number }) {
  const unlocked = stepSeconds(step);
  return (
    <div className="ind-snip w-full" aria-hidden="true">
      <div className="ind-snip__track" style={{ gridTemplateColumns: STEPS.map((s, i) => `${s - (STEPS[i - 1] ?? 0)}fr`).join(' ') }}>
        {STEPS.map((s, i) => {
          const from = STEPS[i - 1] ?? 0;
          const open = s <= unlocked;
          const fill = open ? Math.min(Math.max((elapsed - from) / (s - from), 0), 1) : 0;
          return (
            <span key={s} className={`ind-snip__seg h-[0.8rem]! ${open ? 'ind-snip__seg--open' : ''}`}>
              <span className="absolute inset-0 origin-left bg-acqua will-change-transform" style={{ transform: `scaleX(${fill})` }} />
            </span>
          );
        })}
      </div>
      <div className="ind-snip__labels text-[0.9rem]!" style={{ gridTemplateColumns: STEPS.map((s, i) => `${s - (STEPS[i - 1] ?? 0)}fr`).join(' ') }}>
        {STEPS.map((s) => (
          <span key={s} className={s === unlocked ? 'is-current' : ''}>
            {s}s
          </span>
        ))}
      </div>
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
export function ScreenView(props: ScreenViewProps) {
  useTvScale();
  return (
    <div className="tv-stage relative flex flex-grow flex-col">
      <Stage {...props} />
    </div>
  );
}

function Stage({ snap, onKick, onPick, picked }: ScreenViewProps) {
  const elapsed = useElapsed(snap.audio);
  const playing = snap.audio?.playing === true;
  const joinUrl = snap.code ? `${location.origin}/party/play/${snap.code}` : null;
  const qr = useQr(snap.mode === 'online' && snap.phase === 'lobby' ? joinUrl : null);
  const heading = (
    <Caps>
      Round {snap.round + 1} / {snap.total}
    </Caps>
  );

  if (snap.phase === 'lobby' && snap.mode === 'online') {
    return (
      <div className="grid flex-grow items-center gap-8 landscape:grid-cols-[auto_1fr]">
        <section className="flex flex-col items-center text-center">
          <p className="text-xl text-line">Inquadra il QR oppure vai su</p>
          <p className="text-2xl font-bold">{location.host}/party</p>
          {qr && (
            <img
              src={qr}
              alt="Codice QR per entrare nella stanza"
              width="320"
              height="320"
              className="ind-anim-pop mt-4 h-64 w-64 rounded-lg bg-white p-2 shadow-card"
            />
          )}
          <Caps className="mt-5">Codice</Caps>
          <p className="mt-2 flex gap-[0.4em] font-display text-6xl font-extrabold">
            <span className="sr-only" data-testid="room-code">
              {snap.code}
            </span>
            {(snap.code ?? '').split('').map((ch, i) => (
              <span
                key={i}
                aria-hidden="true"
                className="ind-anim-drop grid h-[1.5em] w-[1.15em] place-items-center rounded-md border-2 border-acqua bg-surface"
                style={{ animationDelay: `${i * 90}ms` }}
              >
                {ch}
              </span>
            ))}
          </p>
        </section>
        <section className="flex h-full flex-col">
          <h2 className="text-3xl font-extrabold">
            Giocatori <span className="text-line tabular-nums">({snap.players.length})</span>
          </h2>
          <Players players={snap.players} onKick={onKick} />
        </section>
      </div>
    );
  }

  if (snap.phase === 'lobby') {
    return (
      <div className="flex flex-grow flex-col items-center justify-center gap-6 text-center">
        <Equalizer className="h-[5rem] text-acqua" />
        <h2 className="ind-anim-pop text-6xl font-extrabold">Pronti a indovinare?</h2>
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
    const seconds = Math.ceil((left * ROUND_MS) / 1000);
    return (
      <div className="flex flex-grow flex-col gap-6">
        <div className="flex items-center justify-between gap-4">
          <div>
            {heading}
            <p className="mt-1 font-display text-4xl font-bold">Che canzone è?</p>
          </div>
          <Timer fraction={left} seconds={seconds} size={110} />
        </div>
        <div className="flex min-h-0 flex-grow flex-col items-center justify-center gap-[1.5vmin]">
          <Equalizer className="h-[10vmin] text-acqua" />
          <p className="font-display text-5xl font-extrabold text-acqua tabular-nums">{points(elapsed * 1000, 1)}</p>
          <p className="text-xl font-bold text-line" aria-live="polite">
            <span className="tabular-nums">
              {snap.answered ?? 0}/{snap.players.length}
            </span>{' '}
            hanno risposto
          </p>
        </div>
        {snap.options && <Options options={snap.options} picked={picked} onPick={onPick} dealKey={`${snap.round}`} />}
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
            <Equalizer className={`h-32 ${playing ? 'text-acqua' : 'text-edge-strong [&_.eq-bar]:[animation-play-state:paused]'}`} />
            <p className="font-display text-4xl font-extrabold">{playing ? 'In ascolto…' : 'Che canzone è?'}</p>
            <p className="text-2xl text-line">
              Ascolto {step + 1} di {STEPS.length} · {stepSeconds(step)} {stepSeconds(step) === 1 ? 'secondo' : 'secondi'}
            </p>
            <p key={step} className="ind-anim-pop rounded-pill bg-acqua px-6 py-2 font-display text-4xl font-extrabold text-on-acqua">
              Vale {stepPoints(step)} {stepPoints(step) === 1 ? 'punto' : 'punti'}
            </p>
          </div>
          <StepBar step={step} elapsed={elapsed} />
        </section>
        <section className="flex flex-col gap-4">
          <Caps>Classifica</Caps>
          <Leaderboard rows={snap.players} showDelta={false} />
        </section>
      </div>
    );
  }

  if (snap.phase === 'reveal' && snap.reveal) {
    const r = snap.reveal;
    return (
      <div className="grid flex-grow items-start gap-8 landscape:grid-cols-2">
        <section className="flex flex-col gap-6">
          <Caps>
            Round {snap.round + 1} / {snap.total}
          </Caps>
          <RevealCard title={r.title} artist={r.artist} artwork={r.artwork} kicker="Era" />
          {snap.mode === 'online' && snap.options && <Options options={snap.options} correct={r.correct} />}
          {snap.mode === 'offline' && (
            <p className={`ind-anim-stamp font-display text-4xl font-extrabold ${r.winner ? 'text-acqua' : 'text-line'}`} style={{ animationDelay: '700ms' }}>
              {r.winner ? `Indovinata da ${r.winner}!` : 'Nessuno l’ha indovinata'}
            </p>
          )}
        </section>
        <section className="flex flex-col gap-4">
          <Caps>Classifica</Caps>
          <Leaderboard rows={snap.players} showDelta />
        </section>
      </div>
    );
  }

  if (snap.phase === 'final') {
    const winner = snap.players[0];
    return (
      <div className="mx-auto flex w-full max-w-4xl flex-grow flex-col gap-6">
        <Confetti />
        <h2 className="ind-anim-stamp text-center text-5xl font-extrabold">Partita finita!</h2>
        {winner && (
          <p className="ind-anim-rise text-center font-display text-3xl font-bold text-acqua" style={{ animationDelay: '1400ms' }}>
            Vince {winner.name}!
          </p>
        )}
        <Podium rows={snap.players} />
        {snap.players.length > 3 && <Leaderboard rows={snap.players.slice(3)} showDelta={false} limit={7} />}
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
        <span className="ind-tag ind-tag--viola text-[0.8rem]!">
          {location.host}/party · <span className="text-acqua">{snap.code}</span>
        </span>
      )}
      {children}
    </header>
  );
}
