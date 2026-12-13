import { useEffect, useState } from 'react';
import { gameTags, type GameTag, type TagIndex } from '../lib/catalog';
import { readJSON, writeJSON } from '../lib/storage';
import { ROUND_CHOICES } from './logic';

const LAST_TAGS_KEY = 'icu:party-tags:v1';
const isStringList = (v: unknown): v is string[] => Array.isArray(v) && v.every((x) => typeof x === 'string');

/** Ultimi tag usati, per riproporli alla partita successiva. */
export function loadLastTags(): string[] {
  return readJSON(LAST_TAGS_KEY, isStringList) ?? [];
}

export function saveLastTags(tags: readonly string[]): void {
  writeJSON(LAST_TAGS_KEY, tags);
}

const EMPTY: TagIndex = { tags: [], count: () => 0 };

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

/** Numeri di canzoni consentiti con i tag scelti (servono abbastanza brani). */
export function allowedRounds(index: TagIndex, selected: readonly string[]): number[] {
  if (!index.tags.length || !selected.length) return [...ROUND_CHOICES];
  const count = index.count(selected);
  return ROUND_CHOICES.filter((n) => n <= count);
}

const years = (t: GameTag) => (t.from && t.to ? (t.from === t.to ? ` · ${t.from}` : ` · ${t.from}–${t.to}`) : '');

/** Scelta di uno o più tag: si gioca con i brani che hanno almeno uno dei tag scelti. */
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
  const count = selected.length ? index.count(selected) : 0;
  return (
    <fieldset>
      <legend className="mb-1 w-full text-center text-sm font-semibold tracking-widest text-line uppercase">Che musica?</legend>
      <p className="mb-3 text-center text-sm text-line">Scegli uno o più tag.</p>
      <div className="flex flex-wrap justify-center gap-2">
        {index.tags.map((t) => {
          const on = selected.includes(t.name);
          return (
            <button
              key={t.name}
              type="button"
              aria-pressed={on}
              onClick={() => toggle(t.name)}
              className={`min-h-11 cursor-pointer rounded-full px-4 py-2 text-left transition ${on ? 'bg-brand ring-2 ring-white' : 'bg-surface ring-1 ring-mg hover:brightness-125'}`}
            >
              <span className="font-bold capitalize">{t.name}</span>
              <span className="ml-2 text-xs opacity-85">
                {t.count}
                {years(t)}
              </span>
            </button>
          );
        })}
      </div>
      <p className="mt-3 text-center text-sm" aria-live="polite">
        {selected.length ? (
          <span>
            <b>{count}</b> brani con {selected.length === 1 ? 'questo tag' : 'almeno uno di questi tag'}
          </span>
        ) : (
          <span className="text-amber-400">Seleziona almeno un tag per iniziare.</span>
        )}
      </p>
    </fieldset>
  );
}

/**
 * Fra una partita e l'altra: riconferma i tag usati («Stessi tag») oppure
 * apri la scelta per cambiarli.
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
        <button type="button" className="mx-auto block text-sm text-line underline" disabled={!selected.length} onClick={() => setEditing(false)}>
          Fatto
        </button>
      </div>
    );
  }
  return (
    <div className="flex w-full flex-wrap items-center justify-center gap-2 text-sm">
      <span className="text-line">Musica:</span>
      {selected.length ? (
        selected.map((t) => (
          <span key={t} className="rounded-full bg-brand/40 px-3 py-1 font-semibold capitalize">
            {t}
          </span>
        ))
      ) : (
        <span>tutto il catalogo</span>
      )}
      <button type="button" className="btn btn-muted" onClick={() => setEditing(true)}>
        Cambia tag
      </button>
    </div>
  );
}
