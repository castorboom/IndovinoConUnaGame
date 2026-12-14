import { browserPopupRedirectResolver, GoogleAuthProvider, onAuthStateChanged, signInWithPopup, signOut, type User } from 'firebase/auth';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ARTISTS } from '../lib/artists';
import { CatalogError, fetchArtistTracks } from '../lib/catalog';
import type { PublishedMeta } from '../lib/published';
import { summarize, type TrackStats } from '../lib/stats';
import { Link } from '../lib/router';
import { auth, firebaseConfigured } from '../party/firebase';
import { parseTags, type Difficulty } from './csv';
import { CsvImport } from './CsvImport';
import { ADMIN_EMAIL, artistId, loadArtists, loadMeta, loadTrackStats, publish, saveArtist, type AdminArtist, type AdminTrack, type TrackStatus } from './store';

/** Brani approvati di default all'import: gli stessi che il gioco usava finora. */
const APPROVED_ON_IMPORT = 40;
const IMPORT_LIMIT = 60;
/** iTunes accetta ~20 richieste al minuto. */
const IMPORT_DELAY = 3500;

const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));

function isAdmin(user: User | null): boolean {
  return Boolean(user && !user.isAnonymous && user.emailVerified && user.email === ADMIN_EMAIL);
}

/**
 * Import di un artista da iTunes. Con `migrate` (import iniziale dell'elenco
 * storico) i primi 40 sono già approvati, come nel gioco di prima; altrimenti
 * entrano tutti «da rivedere».
 */
async function importArtist(name: string, migrate: boolean): Promise<AdminArtist> {
  let found;
  try {
    found = await fetchArtistTracks(name, IMPORT_LIMIT);
  } catch (err) {
    if (!(err instanceof CatalogError) || err.kind !== 'rate') throw err;
    await wait(60_000);
    found = await fetchArtistTracks(name, IMPORT_LIMIT);
  }
  const tracks: AdminTrack[] = found.map((t, i) => ({
    ...t,
    status: migrate ? (i < APPROVED_ON_IMPORT ? 'approved' : 'rejected') : 'pending',
    tags: [],
    themes: [],
    match: 'exact',
  }));
  const pretty = found[0]?.artist && artistId(found[0].artist) === artistId(name) ? found[0].artist : name;
  return saveArtist({ id: artistId(name), name: pretty, enabled: true, tracks, updatedAt: 0 });
}

function Shell({ children }: { children: React.ReactNode }) {
  return (
    <main className="mx-auto max-w-4xl p-5">
      <header className="mb-6 flex items-center justify-between gap-4">
        <Link href="/" className="text-sm text-line underline">
          ← Torna al gioco
        </Link>
        <h1 className="text-xl font-extrabold">Backoffice catalogo</h1>
      </header>
      {children}
    </main>
  );
}

export default function Admin() {
  const [user, setUser] = useState<User | null | undefined>(undefined);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => (auth ? onAuthStateChanged(auth, setUser) : undefined), []);

  const fbAuth = auth;
  if (!firebaseConfigured || !fbAuth) return <Shell>Firebase non è configurato in questa build.</Shell>;
  if (user === undefined) return <Shell>Caricamento…</Shell>;

  const login = async () => {
    setError(null);
    try {
      const provider = new GoogleAuthProvider();
      provider.setCustomParameters({ prompt: 'select_account', login_hint: ADMIN_EMAIL });
      await signInWithPopup(fbAuth, provider, browserPopupRedirectResolver);
    } catch (err) {
      setError(err instanceof Error ? err.message : String(err));
    }
  };

  if (!isAdmin(user)) {
    return (
      <Shell>
        <div className="rounded-2xl bg-surface p-6 text-center ring-1 ring-edge-strong">
          {user && !user.isAnonymous ? (
            <>
              <p>
                L'account <strong>{user.email}</strong> non è autorizzato.
              </p>
              <button className="btn btn-muted mt-4" onClick={() => void signOut(fbAuth)}>
                Esci
              </button>
            </>
          ) : (
            <>
              <p className="mb-4">Accedi con l'account Google dell'amministratore.</p>
              <button className="btn btn-brand" onClick={() => void login()}>
                Accedi con Google
              </button>
            </>
          )}
          {error && <p className="mt-4 text-sm text-negative">{error}</p>}
        </div>
      </Shell>
    );
  }

  return (
    <Shell>
      <Dashboard user={user as User} onLogout={() => void signOut(fbAuth)} />
    </Shell>
  );
}

type Tab = 'catalog' | 'review' | 'import';

function Dashboard({ user, onLogout }: { user: User; onLogout: () => void }) {
  const [artists, setArtists] = useState<AdminArtist[] | null>(null);
  const [meta, setMeta] = useState<PublishedMeta | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>('catalog');
  const [stats, setStats] = useState<Map<number, TrackStats>>(new Map());
  const stop = useRef(false);

  const reload = useCallback(async () => {
    const [list, m] = await Promise.all([loadArtists(), loadMeta()]);
    setArtists(list);
    setMeta(m);
    // Le statistiche sono un di più: se non si leggono, il backoffice funziona comunque.
    loadTrackStats().then(setStats, () => undefined);
  }, []);

  useEffect(() => {
    reload().catch((err: unknown) => setMessage(`Errore di caricamento: ${String(err)}`));
  }, [reload]);

  const merge = useCallback((changed: AdminArtist[]) => {
    setArtists((list) => {
      const byId = new Map((list ?? []).map((a) => [a.id, a]));
      for (const a of changed) byId.set(a.id, a);
      return [...byId.values()].sort((a, b) => a.name.localeCompare(b.name, 'it'));
    });
  }, []);

  const update = useCallback(
    async (artist: AdminArtist) => {
      merge([artist]); // subito a schermo, poi su Firestore
      try {
        merge([await saveArtist(artist)]);
      } catch (err) {
        setMessage(`Salvataggio non riuscito: ${String(err)}`);
      }
    },
    [merge],
  );

  const missing = useMemo(() => {
    const have = new Set(artists?.map((a) => a.id));
    return ARTISTS.filter((name) => !have.has(artistId(name)));
  }, [artists]);

  const runImport = async (names: readonly string[], migrate: boolean) => {
    stop.current = false;
    setMessage(null);
    let done = 0;
    for (const name of names) {
      if (stop.current) break;
      setBusy(`Importo ${name}… (${done + 1}/${names.length})`);
      try {
        merge([await importArtist(name, migrate)]);
      } catch (err) {
        setMessage(`Import di «${name}» non riuscito: ${String(err)}`);
      }
      done++;
      if (done < names.length) await wait(IMPORT_DELAY);
    }
    setBusy(null);
  };

  const runPublish = async () => {
    if (!artists) return;
    if (!confirm("Pubblicare il catalogo? I giocatori lo riceveranno entro un'ora.")) return;
    setBusy('Pubblico…');
    setMessage(null);
    try {
      const result = await publish(artists);
      setMessage(
        `Pubblicati ${result.tracks} brani di ${result.artists} artisti. La Regia del Party li vede subito; il resto del gioco entro 5 minuti.`,
      );
      setMeta(await loadMeta());
    } catch (err) {
      setMessage(`Pubblicazione non riuscita: ${err instanceof Error ? err.message : String(err)}`);
    }
    setBusy(null);
  };

  if (!artists) return <p>Caricamento catalogo…</p>;

  const all = artists.flatMap((a) => a.tracks);
  const pending = all.filter((t) => t.status === 'pending').length;
  const approved = artists.filter((a) => a.enabled).reduce((n, a) => n + a.tracks.filter((t) => t.status === 'approved').length, 0);
  const tagCount = new Set(all.flatMap((t) => t.tags)).size;
  const unpublished = artists.some((a) => a.updatedAt > (meta?.version ?? 0));

  return (
    <div className="grid gap-6">
      <section className="flex flex-wrap items-center justify-between gap-3 text-sm text-line">
        <span>
          Accesso come <strong className="text-fg">{user.email}</strong>
        </span>
        <button className="underline" onClick={onLogout}>
          Esci
        </button>
      </section>

      <section className="grid grid-cols-2 gap-3 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong sm:grid-cols-4">
        <Stat label="Artisti attivi" value={`${artists.filter((a) => a.enabled).length} / ${artists.length}`} />
        <Stat label="Brani in gioco" value={String(approved)} />
        <Stat label="Da rivedere" value={String(pending)} note={pending ? 'non ancora in gioco' : undefined} />
        <Stat
          label="Pubblicato"
          value={meta ? new Date(meta.version).toLocaleString('it-IT', { dateStyle: 'short', timeStyle: 'short' }) : 'mai'}
          note={unpublished ? 'modifiche da pubblicare' : undefined}
        />
      </section>

      <section className="flex flex-wrap items-center gap-3">
        <button className="btn btn-positive" disabled={Boolean(busy)} onClick={() => void runPublish()}>
          Pubblica
        </button>
        {missing.length > 0 && (
          <button className="btn btn-brand" disabled={Boolean(busy)} onClick={() => void runImport(missing, true)}>
            Importa da iTunes {missing.length} artisti dell'elenco storico
          </button>
        )}
        {busy && (
          <button className="btn btn-muted" onClick={() => (stop.current = true)}>
            Interrompi
          </button>
        )}
        <span className="text-sm text-line">{tagCount ? `${tagCount} tag` : ''}</span>
      </section>
      {busy && <p aria-live="polite">{busy}</p>}
      {message && (
        <p role="status" className="rounded-lg bg-surface px-4 py-3 ring-1 ring-edge-strong">
          {message}
        </p>
      )}

      <nav className="flex gap-1 border-b border-edge-strong" role="tablist">
        {(
          [
            ['catalog', 'Catalogo'],
            ['review', `Da rivedere${pending ? ` (${pending})` : ''}`],
            ['import', 'Importa lista'],
          ] as const
        ).map(([id, label]) => (
          <button
            key={id}
            role="tab"
            aria-selected={tab === id}
            className={`rounded-t-lg px-4 py-2 font-semibold ${tab === id ? 'bg-surface ring-1 ring-edge-strong' : 'text-line'}`}
            onClick={() => setTab(id)}
          >
            {label}
          </button>
        ))}
      </nav>

      {tab === 'catalog' && (
        <Catalog artists={artists} stats={stats} busy={Boolean(busy)} onChange={(a) => void update(a)} onAdd={(name) => void runImport([name], false)} />
      )}
      {tab === 'review' && <ReviewQueue artists={artists} onChange={(list) => list.forEach((a) => void update(a))} />}
      {tab === 'import' && <CsvImport artists={artists} onImported={merge} />}
    </div>
  );
}

function Stat({ label, value, note }: { label: string; value: string; note?: string | undefined }) {
  return (
    <div>
      <div className="text-xs uppercase tracking-wide text-line">{label}</div>
      <div className="text-lg font-bold">{value}</div>
      {note && <div className="text-xs text-corallo">{note}</div>}
    </div>
  );
}

const STATUS_LABEL: Record<TrackStatus, string> = { pending: 'Da rivedere', approved: 'In gioco', rejected: 'Escluso' };

function Catalog({
  artists,
  stats,
  busy,
  onChange,
  onAdd,
}: {
  artists: AdminArtist[];
  stats: Map<number, TrackStats>;
  busy: boolean;
  onChange: (next: AdminArtist) => void;
  onAdd: (name: string) => void;
}) {
  const [filter, setFilter] = useState('');
  const [theme, setTheme] = useState('');
  const [open, setOpen] = useState<string | null>(null);
  const [newArtist, setNewArtist] = useState('');
  const themes = useMemo(() => [...new Set(artists.flatMap((a) => a.tracks.flatMap((t) => t.tags)))].sort(), [artists]);
  const q = filter.trim().toLowerCase();
  const shown = artists.filter(
    (a) =>
      (!q || a.name.toLowerCase().includes(q) || a.tracks.some((t) => t.title.toLowerCase().includes(q))) &&
      (!theme || a.tracks.some((t) => t.tags.includes(theme))),
  );

  return (
    <div className="grid gap-3">
      <form
        className="flex flex-wrap gap-2"
        onSubmit={(e) => {
          e.preventDefault();
          const name = newArtist.trim();
          if (name.length < 2) return;
          setNewArtist('');
          onAdd(name);
        }}
      >
        <input
          className="min-w-0 flex-1 rounded-lg bg-surface px-3 py-2 ring-1 ring-edge-strong"
          placeholder="Aggiungi artista da iTunes (i brani entrano da rivedere)"
          value={newArtist}
          onChange={(e) => setNewArtist(e.target.value)}
        />
        <button className="btn btn-brand" disabled={busy}>
          Aggiungi
        </button>
      </form>
      <div className="flex flex-wrap gap-2">
        <input
          className="min-w-0 flex-1 rounded-lg bg-surface px-3 py-2 ring-1 ring-edge-strong"
          placeholder="Cerca artista o titolo…"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />
        {themes.length > 0 && (
          <select className="rounded-lg bg-surface px-3 py-2 ring-1 ring-edge-strong" value={theme} onChange={(e) => setTheme(e.target.value)}>
            <option value="">Tutti i tag</option>
            {themes.map((t) => (
              <option key={t}>{t}</option>
            ))}
          </select>
        )}
      </div>
      <ul className="grid gap-2">
        {shown.map((artist) => (
          <ArtistRow
            key={artist.id}
            artist={artist}
            open={open === artist.id || Boolean(q && !artist.name.toLowerCase().includes(q))}
            highlight={q}
            theme={theme}
            stats={stats}
            onToggleOpen={() => setOpen(open === artist.id ? null : artist.id)}
            onChange={onChange}
          />
        ))}
      </ul>
    </div>
  );
}

function ArtistRow({
  artist,
  open,
  highlight,
  theme,
  stats,
  onToggleOpen,
  onChange,
}: {
  artist: AdminArtist;
  open: boolean;
  highlight: string;
  theme: string;
  stats: Map<number, TrackStats>;
  onToggleOpen: () => void;
  onChange: (next: AdminArtist) => void;
}) {
  const count = (s: TrackStatus) => artist.tracks.filter((t) => t.status === s).length;
  const setTrack = (next: AdminTrack) => onChange({ ...artist, tracks: artist.tracks.map((t) => (t.id === next.id ? next : t)) });
  const visible = artist.tracks.filter(
    (t) => (!theme || t.tags.includes(theme)) && (!highlight || artist.name.toLowerCase().includes(highlight) || t.title.toLowerCase().includes(highlight)),
  );

  return (
    <li className={`rounded-xl bg-surface ring-1 ring-edge-strong ${artist.enabled ? '' : 'opacity-60'}`}>
      <div className="flex items-center gap-3 p-3">
        <input
          type="checkbox"
          aria-label={`Artista attivo: ${artist.name}`}
          checked={artist.enabled}
          onChange={(e) => onChange({ ...artist, enabled: e.target.checked })}
          className="size-5 accent-brand"
        />
        <button className="flex-1 text-left font-semibold" onClick={onToggleOpen} aria-expanded={open}>
          {artist.name}
        </button>
        <span className="text-sm text-line">
          {count('approved')} in gioco
          {count('pending') > 0 && <span className="text-corallo"> · {count('pending')} da rivedere</span>} · {artist.tracks.length} totali
        </span>
      </div>
      {open && (
        <ol className="grid gap-2 border-t border-edge-strong p-3">
          {visible.map((t) => (
            <TrackLine key={t.id} track={t} artistName={artist.name} stats={stats.get(t.id)} onChange={setTrack} />
          ))}
        </ol>
      )}
    </li>
  );
}

function TrackLine({
  track,
  artistName,
  stats,
  onChange,
}: {
  track: AdminTrack;
  artistName: string;
  stats: TrackStats | undefined;
  onChange: (next: AdminTrack) => void;
}) {
  const [tags, setTags] = useState(track.tags.join(', '));
  const summary = summarize(stats);
  return (
    <li className="grid gap-2 rounded-lg p-2 text-sm ring-1 ring-edge sm:grid-cols-[1fr_auto]">
      <div className="min-w-0">
        <div className={track.status === 'rejected' ? 'text-line line-through' : 'font-semibold'}>
          {track.title}
          {track.artist !== artistName && <span className="font-normal text-line"> · {track.artist}</span>}
          {track.match === 'uncertain' && <span className="ml-2 text-xs font-normal text-corallo">abbinamento da verificare</span>}
        </div>
        <div className="mt-1 flex flex-wrap items-center gap-2">
          <select
            aria-label="Stato"
            className="rounded bg-bg px-2 py-1 ring-1 ring-edge-strong"
            value={track.status}
            onChange={(e) => onChange({ ...track, status: e.target.value as TrackStatus })}
          >
            {(Object.keys(STATUS_LABEL) as TrackStatus[]).map((s) => (
              <option key={s} value={s}>
                {STATUS_LABEL[s]}
              </option>
            ))}
          </select>
          <input
            aria-label="Anno"
            className="w-20 rounded bg-bg px-2 py-1 ring-1 ring-edge-strong"
            placeholder="Anno"
            inputMode="numeric"
            defaultValue={track.year ?? ''}
            onBlur={(e) => {
              const year = Number(e.target.value) || undefined;
              if (year !== track.year && (!year || (year >= 1900 && year <= 2100))) onChange({ ...track, year });
            }}
          />
          <select
            aria-label="Difficoltà"
            className="rounded bg-bg px-2 py-1 ring-1 ring-edge-strong"
            value={track.difficulty ?? ''}
            onChange={(e) => onChange({ ...track, difficulty: (e.target.value || undefined) as Difficulty | undefined })}
          >
            <option value="">Difficoltà</option>
            <option value="facile">Facile</option>
            <option value="media">Media</option>
            <option value="difficile">Difficile</option>
          </select>
          <input
            aria-label="Tag"
            className="min-w-32 flex-1 rounded bg-bg px-2 py-1 ring-1 ring-edge-strong"
            placeholder="Tag, separati da virgola"
            value={tags}
            onChange={(e) => setTags(e.target.value)}
            onBlur={() => {
              const next = parseTags(tags);
              if (next.join(',') !== track.tags.join(',')) onChange({ ...track, tags: next });
            }}
          />
          {track.themes.map((th) => (
            <span key={th} className="rounded-full bg-brand/30 px-2 py-0.5 text-xs">
              {th}
              <button
                className="ml-1"
                aria-label={`Togli dal tema ${th}`}
                onClick={() => onChange({ ...track, themes: track.themes.filter((x) => x !== th) })}
              >
                ×
              </button>
            </span>
          ))}
        </div>
        {summary && (
          <div className="mt-1 flex flex-wrap items-center gap-2 text-xs text-line">
            <span>
              {summary.plays} partite · indovinata {Math.round(summary.rate * 100)}%
              {summary.avgAttempt !== null && ` · in media al ${summary.avgAttempt.toFixed(1).replace('.', ',')}° tentativo`}
            </span>
            {summary.suggested && summary.suggested !== track.difficulty && (
              <button className="rounded bg-mg px-2 py-0.5 text-fg" onClick={() => onChange({ ...track, difficulty: summary.suggested ?? undefined })}>
                Imposta «{summary.suggested}» (suggerita)
              </button>
            )}
          </div>
        )}
      </div>
      <audio src={track.previewUrl} controls preload="none" className="h-8 w-48 self-center" />
    </li>
  );
}

/** Coda di revisione: tutti i brani «da rivedere», con approvazione rapida. */
function ReviewQueue({ artists, onChange }: { artists: AdminArtist[]; onChange: (changed: AdminArtist[]) => void }) {
  const queue = artists.flatMap((a) => a.tracks.filter((t) => t.status === 'pending').map((t) => ({ artist: a, track: t })));
  const certain = queue.filter((q) => q.track.match !== 'uncertain');

  const setStatus = (items: typeof queue, status: TrackStatus) => {
    const byArtist = new Map<string, AdminArtist>();
    for (const { artist, track } of items) {
      const current = byArtist.get(artist.id) ?? artist;
      byArtist.set(artist.id, { ...current, tracks: current.tracks.map((t) => (t.id === track.id ? { ...t, status } : t)) });
    }
    onChange([...byArtist.values()]);
  };

  if (!queue.length) return <p className="text-line">Nessun brano da rivedere.</p>;

  return (
    <div className="grid gap-3">
      <div className="flex flex-wrap items-center gap-3">
        <span>
          {queue.length} brani da rivedere, di cui {certain.length} con abbinamento certo.
        </span>
        {certain.length > 0 && (
          <button className="btn btn-positive" onClick={() => setStatus(certain, 'approved')}>
            Approva i {certain.length} certi
          </button>
        )}
      </div>
      <ul className="grid gap-2">
        {queue.map(({ artist, track }) => (
          <li key={`${artist.id}-${track.id}`} className="flex flex-wrap items-center gap-3 rounded-xl bg-surface p-3 ring-1 ring-edge-strong">
            {track.artwork && <img src={track.artwork} alt="" width="48" height="48" className="size-12 rounded" referrerPolicy="no-referrer" />}
            <div className="min-w-0 flex-1">
              <div className="font-semibold">{track.title}</div>
              <div className="text-sm text-line">
                {track.artist}
                {track.year ? ` · ${track.year}` : ''}
                {track.themes.length ? ` · ${track.themes.join(', ')}` : ''}
              </div>
              {track.match === 'uncertain' && <div className="text-xs text-corallo">Abbinamento da verificare: ascolta prima di approvare</div>}
            </div>
            <audio src={track.previewUrl} controls preload="none" className="h-8 w-48" />
            <button className="btn btn-positive" onClick={() => setStatus([{ artist, track }], 'approved')}>
              Approva
            </button>
            <button className="btn btn-muted" onClick={() => setStatus([{ artist, track }], 'rejected')}>
              Scarta
            </button>
          </li>
        ))}
      </ul>
    </div>
  );
}
