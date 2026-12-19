import { useState } from 'react';
import { MAX_ROUNDS, MIN_ROUNDS, ROUND_CHOICES } from './logic';

interface Props {
  value: number;
  /** Quante canzoni permettono gli album scelti (meno di MIN_ROUNDS = nessuna scelta possibile). */
  max: number;
  onChange: (n: number) => void;
  small?: boolean;
}

/** Numero di canzoni: le scelte rapide più «Altro», che apre un campo libero. */
export function RoundPicker({ value, max, onChange, small = false }: Props) {
  const [open, setOpen] = useState(false);
  // Quello che si sta scrivendo: «2» può essere l'inizio di «25», quindi si corregge solo uscendo dal campo.
  const [draft, setDraft] = useState<string | null>(null);
  const custom = open || !ROUND_CHOICES.some((n) => n === value);
  const none = max < MIN_ROUNDS;
  const look = (on: boolean) =>
    `cursor-pointer font-black disabled:cursor-not-allowed disabled:opacity-35 ${small ? 'h-12 min-w-12 rounded-xl' : 'h-14 min-w-14 rounded-2xl text-xl sm:h-16 sm:min-w-16 sm:text-2xl'} ${on ? 'bg-acqua text-on-acqua ring-2 ring-ink' : 'bg-surface'}`;

  const commit = () => {
    const n = Math.round(Number(draft));
    if (draft?.trim() && Number.isFinite(n)) onChange(Math.min(Math.max(n, MIN_ROUNDS), Math.min(max, MAX_ROUNDS)));
    setDraft(null);
  };

  return (
    <div role="group" aria-label="Numero di canzoni" className="flex flex-col items-center gap-3">
      <div className={`flex justify-center ${small ? 'gap-2' : 'gap-2 sm:gap-3'}`}>
        {ROUND_CHOICES.map((n) => (
          <button
            key={n}
            type="button"
            aria-pressed={!custom && n === value}
            aria-label={`${n} canzoni`}
            disabled={n > max}
            onClick={() => {
              setOpen(false);
              onChange(n);
            }}
            className={look(!custom && n === value)}
          >
            {n}
          </button>
        ))}
        <button type="button" aria-expanded={custom && !none} disabled={none} onClick={() => setOpen(true)} className={`${look(custom && !none)} px-3 text-base!`}>
          Altro
        </button>
      </div>
      {custom && !none && (
        <label className="flex items-center gap-3 text-sm text-line">
          <input
            type="number"
            inputMode="numeric"
            min={MIN_ROUNDS}
            max={max}
            value={draft ?? value}
            autoFocus={open}
            onFocus={(e) => e.target.select()}
            onChange={(e) => setDraft(e.target.value)}
            onBlur={commit}
            onKeyDown={(e) => e.key === 'Enter' && e.currentTarget.blur()}
            aria-label="Quante canzoni"
            className="w-24 rounded-xl border border-edge-strong bg-surface px-3 py-2 text-center text-xl font-black text-ink"
          />
          da {MIN_ROUNDS} a {max}
        </label>
      )}
    </div>
  );
}
