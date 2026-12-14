import { useEffect, useMemo, useRef, useState } from 'react';
import { normalize } from '../lib/text';
import { autoMap, buildRows, checkMapping, FIELD_LABELS, parseTable, type Field, type Table } from './csv';
import { applyPlan, LOOKUP_DELAY, planImport, type ImportMode, type PlanAction } from './importCsv';
import { spotifyClient, spotifyStatus } from './spotify';
import { saveArtist, type AdminArtist } from './store';

const FIELDS = Object.keys(FIELD_LABELS) as Field[];

const ACTION_LABEL: Record<PlanAction['kind'], string> = {
  insert: 'Nuovo',
  update: 'Aggiornato',
  'theme-only': 'Già presente',
  duplicate: 'Doppione nel file',
  'not-found': 'Non trovato',
};

type Step = 'source' | 'mapping' | 'analysis' | 'done';

/**
 * Import guidato in 4 passi: 1) file o testo incollato, 2) colonne riconosciute
 * in automatico (modificabili), 3) analisi con anteprima e scelta delle righe,
 * 4) scrittura. Nulla viene salvato prima del passo 4.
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

  useEffect(() => {
    void spotifyStatus().then((s) => setSpotifyOk(s.ok));
  }, []);

  const known = useMemo(() => new Set(artists.map((a) => normalize(a.name))), [artists]);
  const check = checkMapping(mapping);
  const built = useMemo(() => (table && check.ok ? buildRows(table, mapping) : null), [table, mapping, check.ok]);

  const load = (text: string, name: string) => {
    const t = parseTable(text);
    if (!t.rows.length) {
      setResult('Il file è vuoto o non leggibile.');
      return;
    }
    setResult(null);
    setTable(t);
    setMapping(autoMap(t, known));
    if (!theme) setTheme(name);
    setStep('mapping');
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
        const left = Math.max(0, Math.round(((total - done) * LOOKUP_DELAY) / 60000));
        setProgress(`Analizzo ${done}/${total}${left > 0 ? ` · circa ${left} min (ritmo massimo consentito da iTunes)` : ''}`);
      },
      () => stop.current,
      spotifyOk && useSpotify ? spotifyClient : null,
    );
    setProgress(null);
    setPlan(result);
    // Tutte le righe sono selezionate: i brani nuovi entrano comunque «da rivedere».
    setSkip(new Set());
  };

  const write = async () => {
    const chosen = plan.filter((_, i) => !skip.has(i));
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
    setPlan([]);
    setPasted('');
    setTheme('');
    setResult(null);
  };

  const counts = plan.reduce<Record<string, number>>((acc, a) => ({ ...acc, [a.kind]: (acc[a.kind] ?? 0) + 1 }), {});

  return (
    <div className="grid gap-4">
      <ol className="flex flex-wrap gap-2 text-sm">
        {(['source', 'mapping', 'analysis', 'done'] as const).map((s, i) => (
          <li key={s} className={`rounded-full px-3 py-1 ${s === step ? 'bg-acqua text-on-acqua' : 'bg-surface text-line ring-1 ring-edge-strong'}`}>
            {i + 1}. {{ source: 'Sorgente', mapping: 'Colonne', analysis: 'Anteprima', done: 'Fatto' }[s]}
          </li>
        ))}
      </ol>

      {result && <p className="rounded-lg bg-surface px-4 py-3 ring-1 ring-edge-strong">{result}</p>}

      {step === 'source' && (
        <section className="grid gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong">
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

      {step === 'mapping' && table && (
        <section className="grid gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong">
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
                <strong>UPSERT</strong> — aggiunge i nuovi e aggiorna anno, difficoltà e tag di quelli esistenti con i valori del
                file (le celle vuote non cancellano nulla).
              </span>
            </label>
          </fieldset>

          <label className="flex items-center gap-2">
            <input type="checkbox" checked={useSpotify && Boolean(spotifyOk)} disabled={!spotifyOk} onChange={(e) => setUseSpotify(e.target.checked)} />
            <span>
              Identifica i brani con <strong>Spotify</strong> (ISRC, anno, popolarità → difficoltà; anteprima certa se la durata coincide)
              <span className="ml-2 text-sm text-line">
                {spotifyOk === null ? 'verifico…' : spotifyOk ? '· collegato' : '· non disponibile: si usa solo iTunes'}
              </span>
            </span>
          </label>

          {!check.ok && <p className="text-negative">{check.problem}</p>}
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
              Analizza {built?.rows.length ?? 0} righe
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
              <div className="overflow-x-auto rounded-2xl bg-surface ring-1 ring-edge-strong">
                <table className="w-full text-sm">
                  <thead>
                    <tr className="text-left text-line">
                      <th className="p-2">Importa</th>
                      <th className="p-2">Riga</th>
                      <th className="p-2">Nel file</th>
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
