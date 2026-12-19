import { useEffect, useState, type ReactNode } from 'react';
import { CheckIcon, NoteIcon } from '../components/icons';
import { gameTags, type GameTag, type TagIndex } from '../lib/catalog';
import { readJSON, writeJSON } from '../lib/storage';
import { MAX_ROUNDS, MIN_ROUNDS } from './logic';

const LAST_TAGS_KEY = 'icu:party-tags:v1';
const isStringList = (v: unknown): v is string[] => Array.isArray(v) && v.every((x) => typeof x === 'string');

/** Ultimi tag usati, per riproporli alla partita successiva. */
export function loadLastTags(): string[] {
  return readJSON(LAST_TAGS_KEY, isStringList) ?? [];
}

export function saveLastTags(tags: readonly string[]): void {
  writeJSON(LAST_TAGS_KEY, tags);
}

const EMPTY: TagIndex = { tags: [], count: () => 0, total: 0, covers: [] };

/** Tag disponibili nel catalogo pubblicato (lista vuota se non c'è un catalogo con tag). */
export function useGameTags(): { index: TagIndex; ready: boolean } {
  const [index, setIndex] = useState<TagIndex>(EMPTY);
  const [ready, setReady] = useState(false);
  useEffect(() => {
    let alive = true;
    gameTags().then(
      (i) => alive && (setIndex(i), setReady(true)),
      () => alive && setReady(true),
    );
    return () => {
      alive = false;
    };
  }, []);
  return { index, ready };
}

/** Tag ancora esistenti fra quelli salvati (un tag può sparire ripubblicando il catalogo). */
export function keepExisting(selected: readonly string[], tags: readonly GameTag[]): string[] {
  return selected.filter((s) => tags.some((t) => t.name === s));
}

/** Quante canzoni al massimo con i tag scelti (servono abbastanza brani); nessun tag = tutto il catalogo. */
export function maxRounds(index: TagIndex, selected: readonly string[]): number {
  if (!index.tags.length) return MAX_ROUNDS;
  return Math.min(selected.length ? index.count(selected) : index.total, MAX_ROUNDS);
}

/** La scelta fatta, o il massimo permesso dagli album. */
export const clampRounds = (wanted: number, max: number): number => Math.max(Math.min(wanted, max), MIN_ROUNDS);

const years = (t: GameTag) => (t.from && t.to ? (t.from === t.to ? ` · ${t.from}` : ` · ${t.from}–${t.to}`) : '');
/** Card mostrate prima di «Mostra tutti» (4 righe da 3 su telefono, 3 da 4 su tablet). */
const COLLAPSED = 12;
const plural = (n: number) => (n === 1 ? '1 brano' : `${n} brani`);

/** Le copertine del catalogo sono 600×600: per le card ne basta una più piccola. */
const thumb = (url: string, size: number) => url.replace(/\/\d+x\d+bb\./, `/${size}x${size}bb.`);

/** Tinta stabile per nome: la copertina di riserva di un tag senza immagini. */
function hue(name: string): number {
  let h = 0;
  for (const ch of name) h = (h * 31 + ch.charCodeAt(0)) % 360;
  return h;
}

function CoverImage({ src, size }: { src: string; size: number }) {
  return (
    <img
      src={thumb(src, size)}
      alt=""
      loading="lazy"
      decoding="async"
      referrerPolicy="no-referrer"
      className="size-full object-cover"
      onError={(e) => (e.currentTarget.style.visibility = 'hidden')}
    />
  );
}

/** Copertina in stile album: mosaico 2×2 con 4 copertine, una sola altrimenti, colore + iniziale se non ce ne sono. */
function Cover({ name, covers, compact = false }: { name: string; covers: readonly string[]; compact?: boolean }) {
  if (covers.length >= 4) {
    return (
      <div className="grid size-full grid-cols-2 grid-rows-2 bg-surface">
        {covers.slice(0, 4).map((c) => (
          <CoverImage key={c} src={c} size={200} />
        ))}
      </div>
    );
  }
  if (covers[0]) {
    return (
      <div className="size-full bg-surface">
        <CoverImage src={covers[0]} size={300} />
      </div>
    );
  }
  const h = hue(name);
  return (
    <div
      className="flex size-full items-end p-3"
      style={{ background: `linear-gradient(135deg, hsl(${h} 65% 48%), hsl(${(h + 50) % 360} 60% 22%))` }}
    >
      {!compact && <span className="line-clamp-2 text-2xl leading-tight font-black break-words capitalize">{name}</span>}
    </div>
  );
}

/** Copertina di «Tutto il catalogo»: colore del brand e nota musicale. */
function AllCover() {
  return (
    <div className="flex size-full flex-col items-center justify-center gap-2 bg-linear-135 from-acqua via-acqua-brand to-bg">
      <NoteIcon width="44%" height="44%" strokeWidth="1.6" />
    </div>
  );
}

/** Una card "album": copertina quadrata, titolo e sottotitolo; premuta = scelta. */
function AlbumCard({
  on,
  onClick,
  cover,
  title,
  subtitle,
  capitalize = true,
}: {
  on: boolean;
  onClick: () => void;
  cover: ReactNode;
  title: string;
  subtitle: string;
  /** I nomi dei tag sono minuscoli («anni 80»): la card li mostra con l'iniziale maiuscola. */
  capitalize?: boolean;
}) {
  return (
    <button
      type="button"
      aria-pressed={on}
      onClick={onClick}
      className={`group min-w-0 cursor-pointer rounded-xl p-1.5 text-left transition sm:p-2 ${on ? 'bg-surface' : 'hover:bg-surface/70'}`}
    >
      <span
        className={`relative block aspect-square overflow-hidden rounded-lg shadow-lg shadow-black/50 transition ${on ? 'ring-3 ring-brand-light' : 'group-hover:brightness-110'}`}
      >
        {cover}
        {on && (
          <span className="absolute top-1.5 right-1.5 grid size-7 animate-pop place-items-center rounded-full bg-acqua text-on-acqua shadow-md">
            <CheckIcon width="18" height="18" strokeWidth="3" />
          </span>
        )}
      </span>
      <span className={`mt-2 block truncate text-sm font-bold sm:text-base ${capitalize ? 'capitalize' : ''}`}>{title}</span>
      <span className="block truncate text-xs text-line">{subtitle}</span>
    </button>
  );
}

/**
 * Scelta della musica a "album": ogni tag è una card con le copertine dei suoi
 * brani più famosi. Si gioca con i brani che hanno almeno uno dei tag scelti;
 * senza tag (card «Tutto il catalogo») si gioca con tutto il catalogo.
 */
export function TagPicker({
  index,
  selected,
  onChange,
}: {
  index: TagIndex;
  selected: readonly string[];
  onChange: (next: string[]) => void;
}) {
  const toggle = (name: string) => onChange(selected.includes(name) ? selected.filter((s) => s !== name) : [...selected, name]);
  const [expanded, setExpanded] = useState(false);
  const count = selected.length ? index.count(selected) : index.total;
  const all = !selected.length;
  // Come una mensola di album: all'inizio solo i primi, più quelli già scelti.
  const visible = expanded ? index.tags : index.tags.filter((t, i) => i < COLLAPSED - 1 || selected.includes(t.name));
  const hidden = index.tags.length - visible.length;
  return (
    <fieldset>
      <legend className="mb-1 w-full text-center text-sm font-semibold tracking-widest text-line uppercase">Che musica?</legend>
      <p className="mb-3 text-center text-sm text-line">Scegli uno o più album, oppure gioca con tutto il catalogo.</p>
      <div className="-mx-1.5 grid grid-cols-3 gap-0.5 sm:-mx-2 sm:grid-cols-4 sm:gap-1">
        <AlbumCard
          on={all}
          onClick={() => onChange([])}
          cover={<AllCover />}
          title="Tutti i brani"
          subtitle={`${plural(index.total)} · tutto il catalogo`}
          capitalize={false}
        />
        {visible.map((t) => (
          <AlbumCard
            key={t.name}
            on={selected.includes(t.name)}
            onClick={() => toggle(t.name)}
            cover={<Cover name={t.name} covers={t.covers} />}
            title={t.name}
            subtitle={`${plural(t.count)}${years(t)}`}
          />
        ))}
      </div>
      {(hidden > 0 || expanded) && index.tags.length >= COLLAPSED && (
        <button type="button" className="btn btn-muted mx-auto mt-2 flex" aria-expanded={expanded} onClick={() => setExpanded(!expanded)}>
          {expanded ? 'Mostra meno' : `Mostra tutti gli album (${index.tags.length})`}
        </button>
      )}
      <p className="mt-3 text-center text-sm" aria-live="polite">
        {all ? (
          <span>
            <b>{count}</b> brani: nessun album scelto, si gioca con tutto il catalogo
          </span>
        ) : (
          <span>
            <b>{count}</b> brani da {selected.length === 1 ? 'questo album' : `${selected.length} album`}
          </span>
        )}
      </p>
    </fieldset>
  );
}

/**
 * Fra una partita e l'altra: riconferma gli album usati oppure apri la scelta
 * per cambiarli.
 */
export function RematchTags({
  index,
  selected,
  onChange,
}: {
  index: TagIndex;
  selected: readonly string[];
  onChange: (next: string[]) => void;
}) {
  const [editing, setEditing] = useState(false);
  if (!index.tags.length) return null;
  if (editing) {
    return (
      <div className="w-full space-y-3">
        <TagPicker index={index} selected={selected} onChange={onChange} />
        <button type="button" className="mx-auto block text-sm text-line underline" onClick={() => setEditing(false)}>
          Fatto
        </button>
      </div>
    );
  }
  const chip = (key: string, cover: ReactNode, label: string) => (
    <span key={key} className={`flex items-center gap-2 rounded-md bg-surface py-1 pr-3 pl-1 font-semibold ${key === 'all' ? '' : 'capitalize'}`}>
      <span className="block size-7 flex-none overflow-hidden rounded">{cover}</span>
      {label}
    </span>
  );
  return (
    <div className="flex w-full flex-wrap items-center justify-center gap-2 text-sm">
      <span className="text-line">Musica:</span>
      {selected.length
        ? selected.map((t) => chip(t, <Cover name={t} covers={(index.tags.find((x) => x.name === t)?.covers ?? []).slice(0, 1)} compact />, t))
        : chip('all', <AllCover />, 'Tutto il catalogo')}
      <button type="button" className="btn btn-muted" onClick={() => setEditing(true)}>
        Cambia album
      </button>
    </div>
  );
}
