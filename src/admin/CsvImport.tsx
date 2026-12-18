import { useEffect, useMemo, useRef, useState } from 'react';
import { normalize } from '../lib/text';
import { autoMap, buildRows, checkMapping, FIELD_LABELS, parseTable, type Field, type Table } from './csv';
import { applyPlan, LOOKUP_DELAY, planImport, spotifyRows, type ImportMode, type ImportRow, type PlanAction } from './importCsv';
import { loadSpotifyList, spotifyClient, spotifyStatus, type SpotifyList } from './spotify';
import { saveArtist, type AdminArtist } from './store';
import { listNameTag, planHints, SOURCE_LABELS, withTags, type HintSource, type TagHint } from './tagHints';

const FIELDS = Object.keys(FIELD_LABELS) as Field[];

const ACTION_LABEL: Record<PlanAction['kind'], string> = {
  insert: 'Nuovo',
  update: 'Aggiornato',
  'theme-only': 'Già presente',
  duplicate: 'Doppione nella lista',
  'not-found': 'Non trovato',
};

const minutes = (rows: number) => Math.round((rows * LOOKUP_DELAY) / 60000);

type Step = 'source' | 'mapping' | 'analysis' | 'done';

/**
 * Import guidato in 4 passi: 1) file, testo incollato o playlist Spotify,
 * 2) colonne riconosciute in automatico (modificabili) e opzioni, 3) analisi con
 * anteprima, scelta delle righe e dei tag proposti, 4) scrittura. Nulla viene salvato prima del passo 4.
 */
export function CsvImport({ artists, onImported }: { artists: AdminArtist[]; onImported: (changed: AdminArtist[]) => void }) {
  const [step, setStep] = useState<Step>('source');
  const [table, setTable] = useState<Table | null>(null);
  const [mapping, setMapping] = useState<Field[]>([]);
  const [theme, setTheme] = useState('');
  const [mode, setMode] = useState<ImportMode>('insert');
  const [pasted, setPasted] = useState('');
  const [plan, setPlan] = useState<PlanAction[]>([]);
  const [skip, setSkip] = useState<Set<number>>(new Set());
  const [progress, setProgress] = useState<string | null>(null);
  const [result, setResult] = useState<string | null>(null);
  const stop = useRef(false);
  const [spotifyOk, setSpotifyOk] = useState<boolean | null>(null);
  const [useSpotify, setUseSpotify] = useState(true);
  const [links, setLinks] = useState('');
  const [list, setList] = useState<SpotifyList | null>(null);
  const [hints, setHints] = useState<TagHint[][]>([]);
  /** Tag proposti accettati per tutta la lista, e tolti dalla singola riga ("riga:tag"). */
  const [accepted, setAccepted] = useState<Set<string>>(new Set());
  const [dropped, setDropped] = useState<Set<string>>(new Set());

  useEffect(() => {
    void spotifyStatus().then((s) => setSpotifyOk(s.ok));
  }, []);

  const known = useMemo(() => new Set(artists.map((a) => normalize(a.name))), [artists]);
  const check = checkMapping(mapping);
  const built = useMemo<{ rows: ImportRow[]; errors: string[] } | null>(() => {
    if (list) return { rows: spotifyRows(list.tracks), errors: [] };
    return table && check.ok ? buildRows(table, mapping) : null;
  }, [list, table, mapping, check.ok]);

  const load = (text: string, name: string) => {
    const t = parseTable(text);
    if (!t.rows.length) {
      setResult('Il file è vuoto o non leggibile.');
      return;
    }
    setResult(null);
    setList(null);
    setTable(t);
    setMapping(autoMap(t, known));
    if (!theme) setTheme(name);
    setStep('mapping');
  };

  const loadList = async () => {
    setResult(null);
    setProgress('Leggo la playlist da Spotify…');
    try {
      const found = await loadSpotifyList(links, (done, total) => setProgress(`Leggo da Spotify ${done}/${total}…`));
      if (!found.tracks.length) throw new Error('Nessun brano importabile in questa playlist.');
      setTable(null);
      setList(found);
      if (!theme) setTheme(listNameTag(found.name));
      setStep('mapping');
    } catch (err) {
      setResult(err instanceof Error ? err.message : String(err));
    }
    setProgress(null);
  };

  const analyse = async () => {
    if (!built) return;
    stop.current = false;
    setStep('analysis');
    setPlan([]);
    const result = await planImport(
      built.rows,
      artists,
      mode,
      theme.trim(),
      (done, total) => {
        const left = minutes(total - done);
        setProgress(`Analizzo ${done}/${total}${left > 0 ? ` · circa ${left} min (ritmo massimo consentito da iTunes)` : ''}`);
      },
      () => stop.current,
      spotifyOk && useSpotify ? spotifyClient : null,
    );
    setProgress(null);
    setPlan(result);
    const proposed = planHints(result, artists, list?.name || theme);
    setHints(proposed);
    // Il genere di iTunes è approssimativo («Pop» quasi ovunque): si accetta a mano.
    setAccepted(new Set(proposed.flat().filter((h) => h.source !== 'genre').map((h) => h.tag)));
    setDropped(new Set());
    // Tutte le righe sono selezionate: i brani nuovi entrano comunque «da rivedere».
    setSkip(new Set());
  };

  const tagsFor = (i: number) => (hints[i] ?? []).map((h) => h.tag).filter((tag) => accepted.has(tag) && !dropped.has(`${i}:${tag}`));

  const write = async () => {
    const chosen = plan.map((a, i) => withTags(a, tagsFor(i))).filter((_, i) => !skip.has(i));
    const changed = applyPlan(chosen, artists);
    setProgress(`Salvo ${changed.length} artisti…`);
    const saved: AdminArtist[] = [];
    for (const artist of changed) saved.push(await saveArtist(artist));
    setProgress(null);
    const inserted = chosen.filter((a) => a.kind === 'insert').length;
    const updated = chosen.filter((a) => a.kind === 'update').length;
    const themed = chosen.filter((a) => a.kind === 'theme-only').length;
    setResult(
      `Import completato: ${inserted} nuovi (da rivedere), ${updated} aggiornati, ${themed} già presenti` +
        (theme.trim() ? `; a tutti è stato aggiunto il tag «${theme.trim().toLowerCase()}».` : '.'),
    );
    onImported(saved);
    setStep('done');
  };

  const reset = () => {
    setStep('source');
    setTable(null);
    setList(null);
    setLinks('');
    setPlan([]);
    setHints([]);
    setPasted('');
    setTheme('');
    setResult(null);
  };

  const proposals = useMemo(() => {
    const byTag = new Map<string, { sources: Set<HintSource>; count: number }>();
    for (const h of hints.flat()) {
      const entry = byTag.get(h.tag) ?? { sources: new Set<HintSource>(), count: 0 };
      entry.sources.add(h.source);
      entry.count++;
      byTag.set(h.tag, entry);
    }
    return [...byTag].sort((a, b) => b[1].count - a[1].count || a[0].localeCompare(b[0], 'it'));
  }, [hints]);

  const toggle = (set: Set<string>, value: string) => {
    const next = new Set(set);
    if (!next.delete(value)) next.add(value);
    return next;
  };

  const counts = plan.reduce<Record<string, number>>((acc, a) => ({ ...acc, [a.kind]: (acc[a.kind] ?? 0) + 1 }), {});

  return (
    <div className="grid gap-4">
      <ol className="flex flex-wrap gap-2 text-sm">
        {(['source', 'mapping', 'analysis', 'done'] as const).map((s, i) => (
          <li key={s} className={`rounded-full px-3 py-1 ${s === step ? 'bg-acqua text-on-acqua' : 'bg-surface text-line ring-1 ring-edge-strong'}`}>
            {i + 1}. {{ source: 'Sorgente', mapping: list ? 'Opzioni' : 'Colonne', analysis: 'Anteprima', done: 'Fatto' }[s]}
          </li>
        ))}
      </ol>

      {result && <p className="rounded-lg bg-surface px-4 py-3 ring-1 ring-edge-strong">{result}</p>}

      {step === 'source' && (
        <section className="grid gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong">
          <form
            className="grid gap-2"
            onSubmit={(e) => {
              e.preventDefault();
              void loadList();
            }}
          >
            <label className="grid gap-1">
              <span className="font-semibold">Playlist di Spotify</span>
              <span className="text-sm text-line">
                Incolla il link di una playlist pubblica. Per quelle create da Spotify, che non sono leggibili, apri l'app per computer,
                seleziona i brani (Ctrl+A), copiali (Ctrl+C) e incolla qui i link.
              </span>
              <textarea
                rows={2}
                className="rounded-lg bg-bg px-3 py-2 text-sm ring-1 ring-edge-strong"
                placeholder="https://open.spotify.com/playlist/…"
                value={links}
                onChange={(e) => setLinks(e.target.value)}
              />
            </label>
            <button className="btn btn-brand justify-self-start" disabled={!links.trim() || !spotifyOk || Boolean(progress)}>
              Leggi da Spotify
            </button>
            {spotifyOk === false && <p className="text-sm text-corallo">Spotify non è collegato: usa un file o incolla la lista.</p>}
            {progress && <p aria-live="polite">{progress}</p>}
          </form>
          <div className="text-center text-sm text-line">oppure</div>
          <label className="grid gap-1">
            <span className="font-semibold">Carica un file CSV</span>
            <span className="text-sm text-line">
              Da Excel: File → Salva con nome → «CSV (delimitato dal separatore di elenco)». Il nome del file viene proposto come tag della lista.
            </span>
            <input
              type="file"
              accept=".csv,.tsv,.txt,text/csv,text/plain"
              onChange={async (e) => {
                const file = e.target.files?.[0];
                if (file) load(await file.text(), file.name.replace(/\.[^.]+$/, ''));
              }}
            />
          </label>
          <div className="text-center text-sm text-line">oppure</div>
          <label className="grid gap-1">
            <span className="font-semibold">Incolla da Excel o Google Sheets</span>
            <textarea
              rows={6}
              className="rounded-lg bg-bg px-3 py-2 font-mono text-sm ring-1 ring-edge-strong"
              placeholder={'Artista\tTitolo\tAnno\nVasco Rossi\tAlbachiara\t1979'}
              value={pasted}
              onChange={(e) => setPasted(e.target.value)}
            />
          </label>
          <button className="btn btn-brand justify-self-start" disabled={!pasted.trim()} onClick={() => load(pasted, '')}>
            Continua
          </button>
        </section>
      )}

      {step === 'mapping' && (table || list) && (
        <section className="grid gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong">
          {list && (
            <div>
              <p className="font-semibold">{list.name || 'Brani incollati da Spotify'}</p>
              <p className="text-sm text-line">
                {list.tracks.length} brani{list.owner ? ` · di ${list.owner}` : ''}
                {list.skipped > 0 && ` · ${list.skipped} elementi saltati (podcast, file locali o brani non disponibili)`}
              </p>
            </div>
          )}
          {table && (
            <>
          <p className="text-sm text-line">
            {table.rows.length} righe {table.hasHeader ? 'con intestazione' : 'senza intestazione'}. Ho riconosciuto le colonne in
            automatico: correggi se serve.
          </p>
          <div className="overflow-x-auto">
            <table className="w-full text-sm">
              <thead>
                <tr className="text-left text-line">
                  <th className="p-2">Colonna</th>
                  <th className="p-2">Esempi</th>
                  <th className="p-2">Corrisponde a</th>
                </tr>
              </thead>
              <tbody>
                {table.headers.map((h, i) => (
                  <tr key={i} className="border-t border-edge-strong">
                    <td className="p-2 font-semibold">{h}</td>
                    <td className="max-w-xs truncate p-2 text-line">
                      {table.rows
                        .slice(0, 3)
                        .map((r) => r[i])
                        .filter(Boolean)
                        .join(' · ')}
                    </td>
                    <td className="p-2">
                      <select
                        className="rounded bg-bg px-2 py-1 ring-1 ring-edge-strong"
                        value={mapping[i]}
                        onChange={(e) => setMapping(mapping.map((m, j) => (j === i ? (e.target.value as Field) : m)))}
                      >
                        {FIELDS.map((f) => (
                          <option key={f} value={f}>
                            {FIELD_LABELS[f]}
                          </option>
                        ))}
                      </select>
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
            </>
          )}

          <label className="grid gap-1">
            <span className="font-semibold">Tag per tutte le righe (facoltativo)</span>
            <input
              className="rounded-lg bg-bg px-3 py-2 ring-1 ring-edge-strong"
              placeholder="Es. anni 80 — nel Party si sceglie la musica per tag"
              value={theme}
              onChange={(e) => setTheme(e.target.value)}
            />
          </label>

          <fieldset className="grid gap-2">
            <legend className="mb-1 font-semibold">Modalità</legend>
            <label className="flex gap-2">
              <input type="radio" name="mode" checked={mode === 'insert'} onChange={() => setMode('insert')} />
              <span>
                <strong>INSERT</strong> — aggiunge solo i brani nuovi; quelli già in catalogo restano come sono (ricevono solo il
                tag della lista).
              </span>
            </label>
            <label className="flex gap-2">
              <input type="radio" name="mode" checked={mode === 'upsert'} onChange={() => setMode('upsert')} />
              <span>
                <strong>UPSERT</strong> — aggiunge i nuovi e aggiorna anno, difficoltà e tag di quelli esistenti con i valori
                della lista e con i tag proposti che confermi (le celle vuote non cancellano nulla).
              </span>
            </label>
          </fieldset>

          {!list && (
          <label className="flex items-center gap-2">
            <input type="checkbox" checked={useSpotify && Boolean(spotifyOk)} disabled={!spotifyOk} onChange={(e) => setUseSpotify(e.target.checked)} />
            <span>
              Identifica i brani con <strong>Spotify</strong> (ISRC, anno, popolarità → difficoltà; anteprima certa se la durata coincide)
              <span className="ml-2 text-sm text-line">
                {spotifyOk === null ? 'verifico…' : spotifyOk ? '· collegato' : '· non disponibile: si usa solo iTunes'}
              </span>
            </span>
          </label>
          )}

          {table && !check.ok && <p className="text-negative">{check.problem}</p>}
          {built && built.errors.length > 0 && (
            <details className="text-sm">
              <summary className="cursor-pointer text-corallo">{built.errors.length} avvisi sulle righe</summary>
              <ul className="mt-2 list-disc pl-5 text-line">
                {built.errors.slice(0, 50).map((e) => (
                  <li key={e}>{e}</li>
                ))}
              </ul>
            </details>
          )}
          <div className="flex gap-3">
            <button className="btn btn-muted" onClick={reset}>
              Indietro
            </button>
            <button className="btn btn-brand" disabled={!built?.rows.length} onClick={() => void analyse()}>
              Analizza {built?.rows.length ?? 0} {list ? 'brani' : 'righe'}
              {minutes(built?.rows.length ?? 0) > 0 && ` (fino a ${minutes(built?.rows.length ?? 0)} min)`}
            </button>
          </div>
        </section>
      )}

      {step === 'analysis' && (
        <section className="grid gap-4">
          {progress && (
            <div className="flex items-center gap-3">
              <p aria-live="polite">{progress}</p>
              {!plan.length && (
                <button className="btn btn-muted" onClick={() => (stop.current = true)}>
                  Interrompi
                </button>
              )}
            </div>
          )}
          {plan.length > 0 && (
            <>
              <div className="flex flex-wrap gap-2 text-sm">
                {Object.entries(counts).map(([k, n]) => (
                  <span key={k} className="rounded-full bg-surface px-3 py-1 ring-1 ring-edge-strong">
                    {ACTION_LABEL[k as PlanAction['kind']]}: <strong>{n}</strong>
                  </span>
                ))}
              </div>
              {proposals.length > 0 && (
                <section className="grid gap-3 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong">
                  <div>
                    <h2 className="font-semibold">Tag proposti</h2>
                    <p className="text-sm text-line">
                      Tocca un tag per aggiungerlo o toglierlo da tutta la lista; sui singoli brani lo togli nella tabella. Nel Party un tag si
                      può scegliere da 4 brani in su.
                    </p>
                  </div>
                  <div className="flex flex-wrap gap-2">
                    {proposals.map(([tag, { sources, count }]) => (
                      <button
                        key={tag}
                        aria-pressed={accepted.has(tag)}
                        title={[...sources].map((s) => SOURCE_LABELS[s]).join(', ')}
                        className={`rounded-full px-3 py-1 text-sm ${accepted.has(tag) ? 'bg-acqua text-on-acqua' : 'bg-bg text-line ring-1 ring-edge-strong'}`}
                        onClick={() => setAccepted(toggle(accepted, tag))}
                      >
                        {accepted.has(tag) ? '✓ ' : '+ '}
                        <strong>{tag}</strong> · {count} · {[...sources].map((s) => SOURCE_LABELS[s]).join(', ')}
                      </button>
                    ))}
                  </div>
                </section>
              )}
              <div className="overflow-x-auto rounded-2xl bg-surface ring-1 ring-edge-strong">
                <table className="w-full text-sm">
                  <thead>
                    <tr className="text-left text-line">
                      <th className="p-2">Importa</th>
                      <th className="p-2">Riga</th>
                      <th className="p-2">Nella lista</th>
                      <th className="p-2">Esito</th>
                      <th className="p-2">Anteprima</th>
                    </tr>
                  </thead>
                  <tbody>
                    {plan.map((a, i) => {
                      const writable = a.kind === 'insert' || a.kind === 'update' || a.kind === 'theme-only';
                      return (
                        <tr key={i} className="border-t border-edge-strong align-middle">
                          <td className="p-2">
                            {writable && (
                              <input
                                type="checkbox"
                                checked={!skip.has(i)}
                                onChange={(e) => {
                                  const next = new Set(skip);
                                  if (e.target.checked) next.delete(i);
                                  else next.add(i);
                                  setSkip(next);
                                }}
                              />
                            )}
                          </td>
                          <td className="p-2 text-line">{a.row.line}</td>
                          <td className="p-2">
                            {a.row.artist} – {a.row.title}
                          </td>
                          <td className="p-2">
                            <span className={a.kind === 'not-found' ? 'text-negative' : a.kind === 'duplicate' ? 'text-line' : ''}>
                              {ACTION_LABEL[a.kind]}
                            </span>
                            {a.kind === 'insert' && (
                              <>
                                <span className={`ml-2 text-xs ${a.track.match === 'exact' ? 'text-brand-light' : 'text-corallo'}`}>
                                  {a.track.match === 'exact' ? 'abbinamento certo' : `da verificare: «${a.track.artist} – ${a.track.title}»`}
                                </span>
                                <span className="block text-xs text-line">
                                  {[
                                    a.track.spotifyId ? 'Spotify ✓' : 'solo iTunes',
                                    a.track.year,
                                    a.track.difficulty,
                                    a.track.popularity !== undefined ? `popolarità ${a.track.popularity}` : null,
                                  ]
                                    .filter(Boolean)
                                    .join(' · ')}
                                </span>
                              </>
                            )}
                            {(a.kind === 'insert' || a.kind === 'update') && (
                              <span className="mt-1 flex flex-wrap gap-1 text-xs">
                                {(a.kind === 'insert' ? a.track : a.after).tags.map((tag) => (
                                  <span key={tag} className="rounded-full bg-bg px-2 py-0.5 text-line">
                                    {tag}
                                  </span>
                                ))}
                                {tagsFor(i).map((tag) => (
                                  <span key={tag} className="rounded-full bg-brand/30 px-2 py-0.5">
                                    {tag}
                                    <button
                                      className="ml-1"
                                      aria-label={`Togli il tag ${tag} da ${a.row.title}`}
                                      onClick={() => setDropped(toggle(dropped, `${i}:${tag}`))}
                                    >
                                      ×
                                    </button>
                                  </span>
                                ))}
                              </span>
                            )}
                            {a.kind === 'not-found' && <span className="ml-2 text-xs text-line">{a.reason}</span>}
                          </td>
                          <td className="p-2">
                            {a.kind === 'insert' && <audio src={a.track.previewUrl} controls preload="none" className="h-8 w-44" />}
                          </td>
                        </tr>
                      );
                    })}
                  </tbody>
                </table>
              </div>
              <div className="flex gap-3">
                <button className="btn btn-muted" onClick={() => setStep('mapping')}>
                  Indietro
                </button>
                <button
                  className="btn btn-positive"
                  disabled={Boolean(progress) || !plan.some((a, i) => !skip.has(i) && a.kind !== 'duplicate' && a.kind !== 'not-found')}
                  onClick={() => void write()}
                >
                  Importa le righe selezionate
                </button>
              </div>
            </>
          )}
        </section>
      )}

      {step === 'done' && (
        <button className="btn btn-brand justify-self-start" onClick={reset}>
          Importa un'altra lista
        </button>
      )}
    </div>
  );
}
