/**
 * Componenti di gioco del design system «L'Indovino con Una!» (classi `ind-*`
 * di `components.css`): stesse strutture e animazioni da quiz del sistema.
 * Le misure si possono ritoccare con le utility di Tailwind, che vincono sul
 * layer dei componenti (così sulla TV scalano con `rem`).
 */
import { useEffect, useMemo, useRef, useState, type CSSProperties, type ReactNode } from 'react';
import { NoteIcon } from '../components/icons';

/** Indice per lo scarto delle animazioni in sequenza (`--i`). */
export const stagger = (i: number) => ({ '--i': i }) as CSSProperties;

const AVATAR_COLORS = ['viola', 'acqua', 'corallo', 'menta'] as const;

function hash(text: string): number {
  let h = 0;
  for (const ch of text) h = (h * 31 + ch.charCodeAt(0)) >>> 0;
  return h;
}

/** Avatar: il glifo scelto dal giocatore (o l'iniziale) su uno dei quattro colori del sistema. */
export function Avatar({ name, avatar, className = '' }: { name: string; avatar?: string; className?: string }) {
  const color = AVATAR_COLORS[hash(name) % AVATAR_COLORS.length];
  return (
    <span className={`ind-av ind-av--${color} ${className}`} aria-hidden="true">
      {avatar || name.trim().charAt(0).toUpperCase() || '?'}
    </span>
  );
}

const LETTERS = ['A', 'B', 'C', 'D'] as const;
const SLOTS = ['a', 'b', 'c', 'd'] as const;

/** Le opzioni sono «Artista – Titolo»: sulla carta il titolo è in evidenza, l'artista sotto. */
export function splitOption(label: string): { title: string; artist?: string } {
  const at = label.indexOf(' – ');
  return at < 0 ? { title: label } : { artist: label.slice(0, at), title: label.slice(at + 3) };
}

export type AnswerState = 'idle' | 'selected' | 'correct' | 'wrong' | 'dimmed';

/**
 * Carta risposta A–D: la lettera resta sempre visibile (il daltonico gioca
 * leggendola). `deal` la fa arrivare distribuita; alla rivelazione la giusta
 * brilla col timbro «✓ Giusta», le altre si spengono.
 */
export function AnswerCard({
  index,
  label,
  state = 'idle',
  deal = false,
  badge,
  onClick,
  className = '',
}: {
  index: number;
  label: string;
  state?: AnswerState;
  deal?: boolean;
  badge?: ReactNode;
  onClick?: () => void;
  className?: string;
}) {
  const { title, artist } = splitOption(label);
  const cls = `ind-ans ind-ans--${SLOTS[index] ?? 'a'} ${state === 'idle' ? '' : `ind-ans--${state}`} ${deal ? 'ind-anim-deal' : ''} ${className}`;
  const body = (
    <>
      <span className="ind-ans__letter">{LETTERS[index]}</span>
      <span className="ind-ans__text">
        <span className="ind-ans__title">{title}</span>
        {artist && <span className="ind-ans__artist">{artist}</span>}
      </span>
      {badge && <span className="ind-ans__badge">{badge}</span>}
    </>
  );
  return onClick ? (
    <button type="button" className={cls} style={stagger(index)} onClick={onClick}>
      {body}
    </button>
  ) : (
    <div className={`${cls} cursor-default`} style={stagger(index)}>
      {body}
    </div>
  );
}

/** Un numero che conta fino al nuovo valore (punteggi in classifica). */
export function Counter({ value, duration = 900 }: { value: number; duration?: number }) {
  const [shown, setShown] = useState(value);
  const from = useRef(value);
  useEffect(() => {
    const start = from.current;
    if (start === value || matchMedia('(prefers-reduced-motion: reduce)').matches) {
      from.current = value;
      setShown(value);
      return;
    }
    const t0 = performance.now();
    let raf = 0;
    const step = (t: number) => {
      const k = Math.min((t - t0) / duration, 1);
      const eased = 1 - (1 - k) ** 3;
      setShown(Math.round(start + (value - start) * eased));
      if (k < 1) raf = requestAnimationFrame(step);
      else from.current = value;
    };
    raf = requestAnimationFrame(step);
    return () => {
      cancelAnimationFrame(raf);
      from.current = value;
    };
  }, [value, duration]);
  return <span className="ind-counter">{shown}</span>;
}

export interface BoardRow {
  id: string;
  name: string;
  avatar?: string;
  score: number;
  position: number;
  delta?: number;
  streak?: number;
}

/** Classifica: righe che salgono una dopo l'altra, il primo in acqua, punteggi che contano. */
export function Leaderboard({
  rows,
  showDelta = false,
  limit = 8,
  me,
  className = '',
}: {
  rows: readonly BoardRow[];
  showDelta?: boolean;
  limit?: number;
  me?: string;
  className?: string;
}) {
  return (
    <ol className={`ind-lb ${className}`} aria-label="Classifica">
      {rows.slice(0, limit).map((r, i) => (
        <li
          key={r.id}
          className={`ind-lb__row ind-anim-rise ${r.position === 1 && r.score > 0 ? 'ind-lb__row--first' : r.id === me ? 'ind-lb__row--me' : ''}`}
          style={stagger(i)}
        >
          <span className="ind-lb__rank">{r.position}</span>
          <Avatar name={r.name} avatar={r.avatar} />
          <span className="ind-lb__name">
            {r.name}
            {showDelta && (r.streak ?? 0) > 1 && <span className="ind-lb__move is-up">Serie ×{r.streak}</span>}
          </span>
          <span className="ind-lb__pts">
            <Counter value={r.score} />
            {showDelta && (r.delta ?? 0) > 0 && <span className="ind-lb__delta">+{r.delta}</span>}
          </span>
        </li>
      ))}
      {rows.length > limit && <li className="ind-lb__more">…e altri {rows.length - limit}</li>}
    </ol>
  );
}

/** Rivelazione del brano: la copertina gira come una carta, poi salgono titolo e artista. */
export function RevealCard({
  title,
  artist,
  artwork,
  kicker = 'Era',
  className = '',
}: {
  title: string;
  artist: string;
  artwork?: string;
  kicker?: string;
  className?: string;
}) {
  return (
    <div className={`ind-reveal ${className}`}>
      <div className="ind-reveal__cover ind-anim-flip">
        {artwork ? (
          <img src={artwork} alt="" referrerPolicy="no-referrer" />
        ) : (
          <span className="ind-reveal__ph">
            <NoteIcon width="40%" height="40%" />
          </span>
        )}
        <span className="ind-reveal__shine" aria-hidden="true" />
      </div>
      <div className="ind-reveal__text">
        <span className="ind-reveal__kicker ind-anim-rise" style={stagger(1)}>
          {kicker}
        </span>
        <span className="ind-reveal__title ind-anim-rise" style={stagger(2)}>
          {title}
        </span>
        <span className="ind-reveal__artist ind-anim-rise" style={stagger(3)}>
          {artist}
        </span>
      </div>
    </div>
  );
}

/** Punti guadagnati: «+850» che scatta e sale, con un'etichetta. */
export function ScoreBurst({ points, label, className = '' }: { points: number; label?: string; className?: string }) {
  return (
    <span className={`ind-burst ${className}`}>
      <span className="ind-burst__pts">+{points}</span>
      {label && <span className="ind-burst__label">{label}</span>}
    </span>
  );
}

/** Timer ad anello: acqua, poi corallo che pulsa negli ultimi 5 secondi. */
export function Timer({ fraction, seconds, size = 96, className = '' }: { fraction: number; seconds: number; size?: number; className?: string }) {
  const stroke = Math.max(6, size / 12);
  const r = (size - stroke) / 2;
  const c = 2 * Math.PI * r;
  const urgent = seconds <= 5 && seconds > 0;
  return (
    <span
      className={`ind-timer ${urgent ? 'ind-timer--urgent' : ''} ${seconds === 0 ? 'ind-timer--done' : ''} ${className}`}
      role="timer"
      aria-label={`${seconds} secondi`}
    >
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} aria-hidden="true">
        <circle className="ind-timer__track" cx={size / 2} cy={size / 2} r={r} strokeWidth={stroke} />
        <circle
          className="ind-timer__bar"
          cx={size / 2}
          cy={size / 2}
          r={r}
          strokeWidth={stroke}
          strokeDasharray={c}
          strokeDashoffset={c * (1 - Math.min(Math.max(fraction, 0), 1))}
          style={{ transitionDuration: '200ms' }}
        />
      </svg>
      <span key={seconds} className={`ind-timer__num ${urgent ? 'ind-anim-tick' : ''}`} style={{ fontSize: size * 0.36 }}>
        {seconds}
      </span>
    </span>
  );
}

const CONFETTI_COLORS = ['acqua', 'corallo', 'viola', 'giallo', 'menta'] as const;

/** Coriandoli per la fine partita (spariscono con «riduci movimento»). */
export function Confetti({ count = 70 }: { count?: number }) {
  const pieces = useMemo(
    () =>
      Array.from({ length: count }, (_, i) => ({
        left: Math.random() * 100,
        delay: Math.random() * 1.6,
        duration: 2.6 + Math.random() * 2.2,
        drift: `${Math.round((Math.random() - 0.5) * 240)}px`,
        rot: `${Math.round(360 + Math.random() * 720)}deg`,
        color: CONFETTI_COLORS[i % CONFETTI_COLORS.length],
        shape: i % 3,
      })),
    [count],
  );
  return (
    <div className="ind-conf" aria-hidden="true">
      {pieces.map((p, i) => (
        <span
          key={i}
          className={`ind-conf__p ind-conf__p--${p.color} ${p.shape ? `ind-conf__p--s${p.shape}` : ''}`}
          style={{ left: `${p.left}%`, animationDelay: `${p.delay}s`, animationDuration: `${p.duration}s`, '--drift': p.drift, '--rot': p.rot } as CSSProperties}
        />
      ))}
    </div>
  );
}

/** Podio dei primi tre: i gradini crescono (3°, 2°, 1°), i nomi saltano dentro, poi i coriandoli. */
export function Podium({ rows, className = '' }: { rows: readonly BoardRow[]; className?: string }) {
  const top = rows.slice(0, 3);
  // Ordine sul palco: 2° a sinistra, 1° al centro, 3° a destra.
  const order = [top[1], top[0], top[2]].filter((r): r is BoardRow => Boolean(r));
  const heights: Record<number, string> = { 1: '11em', 2: '8em', 3: '6em' };
  const growOrder: Record<number, number> = { 3: 0, 2: 1, 1: 2 };
  return (
    <div className={`ind-podium ${className}`}>
      <ol className="ind-podium__row" aria-label="Podio">
        {order.map((r) => {
          const place = Math.min(r.position, 3);
          return (
            <li key={r.id} className={`ind-podium__col ind-podium__col--${place}`}>
              <span className="ind-podium__who ind-anim-pop" style={{ animationDelay: `${600 + growOrder[place]! * 250}ms` }}>
                <Avatar name={r.name} avatar={r.avatar} />
                <span className="ind-podium__name">{r.name}</span>
                <span className="ind-podium__pts">{r.score} punti</span>
              </span>
              <span className="ind-podium__step ind-anim-grow" style={{ ...stagger(growOrder[place]!), height: heights[place] }}>
                <span className="ind-podium__place">{r.position}</span>
              </span>
            </li>
          );
        })}
      </ol>
    </div>
  );
}

/** Pannello di esito sul telefono del giocatore: giusta, sbagliata, tempo scaduto, risposta inviata. */
export function FeedbackPanel({
  kind,
  title,
  mark,
  children,
  className = '',
}: {
  kind: 'correct' | 'wrong' | 'timeout' | 'sent';
  title: string;
  mark: ReactNode;
  children?: ReactNode;
  className?: string;
}) {
  const motion = kind === 'wrong' ? 'ind-anim-shake' : 'ind-anim-pop';
  return (
    <div className={`ind-fb ind-fb--${kind} ${className}`}>
      <span className={`ind-fb__mark ${motion}`}>{mark}</span>
      <p className="ind-fb__title ind-anim-stamp">{title}</p>
      {children}
    </div>
  );
}
