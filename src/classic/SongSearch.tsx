import { useEffect, useId, useState, type KeyboardEvent } from 'react';
import { CatalogError, searchTracks, trackLabel, type Track } from '../lib/catalog';

type Status = 'idle' | 'loading' | 'done' | 'rate' | 'network';

const MESSAGES: Partial<Record<Status, string>> = {
  loading: 'Ricerca…',
  rate: 'Troppe ricerche: riprova tra qualche secondo.',
  network: 'Ricerca non disponibile: controlla la connessione.',
};

/** Casella di ricerca con suggerimenti (combobox accessibile da tastiera). */
export function SongSearch({ onSelect }: { onSelect: (track: Track | null) => void }) {
  const listId = useId();
  const [text, setText] = useState('');
  const [picked, setPicked] = useState<Track | null>(null);
  const [options, setOptions] = useState<Track[]>([]);
  const [status, setStatus] = useState<Status>('idle');
  const [open, setOpen] = useState(false);
  const [active, setActive] = useState(0);

  const term = text.trim();
  const searchable = !picked && term.length >= 3;

  useEffect(() => {
    if (!searchable) return;
    const ctrl = new AbortController();
    const timer = setTimeout(() => {
      setStatus('loading');
      searchTracks(term, ctrl.signal).then(
        (found) => {
          setOptions(found);
          setActive(0);
          setStatus('done');
        },
        (err: unknown) => {
          if (ctrl.signal.aborted) return;
          setOptions([]);
          setStatus(err instanceof CatalogError && err.kind === 'rate' ? 'rate' : 'network');
        },
      );
    }, 350);
    return () => {
      clearTimeout(timer);
      ctrl.abort();
    };
  }, [term, searchable]);

  const choose = (track: Track) => {
    setPicked(track);
    setText(trackLabel(track));
    setOpen(false);
    onSelect(track);
  };

  const onKeyDown = (e: KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Escape') setOpen(false);
    if (!open || !options.length) return;
    if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      const step = e.key === 'ArrowDown' ? 1 : -1;
      setActive((i) => (i + step + options.length) % options.length);
    } else if (e.key === 'Enter') {
      const track = options[active];
      if (track) {
        e.preventDefault();
        choose(track);
      }
    }
  };

  const visible = open && searchable;
  const message =
    MESSAGES[status] ?? (status === 'done' && !options.length ? 'Nessuna corrispondenza' : undefined);

  return (
    <div className="relative">
      {visible && (
        <ul
          id={listId}
          role="listbox"
          className="absolute bottom-full z-20 mb-1 max-h-56 w-full overflow-auto rounded border border-edge-strong bg-surface shadow-xl"
        >
          {options.map((track, i) => (
            <li
              key={track.id}
              id={`${listId}-${i}`}
              role="option"
              aria-selected={i === active}
              className={`cursor-pointer px-3 py-2 text-sm ${i === active ? 'bg-acqua text-on-acqua' : ''}`}
              onMouseEnter={() => setActive(i)}
              onMouseDown={(e) => {
                e.preventDefault();
                choose(track);
              }}
            >
              {trackLabel(track)}
            </li>
          ))}
          {!options.length && message && (
            <li className="px-3 py-2 text-sm text-line" role="status">
              {message}
            </li>
          )}
        </ul>
      )}
      <input
        type="search"
        role="combobox"
        aria-expanded={visible}
        aria-controls={listId}
        aria-autocomplete="list"
        aria-activedescendant={visible && options.length ? `${listId}-${active}` : undefined}
        aria-label="Cerca la canzone"
        autoComplete="off"
        enterKeyHint="search"
        placeholder="Inserisci il titolo della canzone"
        className="w-full rounded border border-edge-strong bg-sunken px-3 py-2.5 text-ink placeholder:text-faint"
        value={text}
        maxLength={80}
        onChange={(e) => {
          setText(e.target.value);
          setOpen(true);
          if (picked) {
            setPicked(null);
            onSelect(null);
          }
        }}
        onFocus={() => setOpen(true)}
        onBlur={() => setOpen(false)}
        onKeyDown={onKeyDown}
      />
      {term.length > 0 && term.length < 3 && (
        <p className="mt-1 text-xs text-line">Inserisci almeno 3 caratteri per cercare</p>
      )}
    </div>
  );
}
