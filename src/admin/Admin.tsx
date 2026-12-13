import { browserPopupRedirectResolver, GoogleAuthProvider, onAuthStateChanged, signInWithPopup, signOut, type User } from 'firebase/auth';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import { ARTISTS } from '../lib/artists';
import { CatalogError, fetchArtistTracks } from '../lib/catalog';
import type { PublishedMeta } from '../lib/published';
import { Link } from '../lib/router';
import { auth, firebaseConfigured } from '../party/firebase';
import { ADMIN_EMAIL, artistId, loadArtists, loadMeta, publish, saveArtist, type AdminArtist, type AdminTrack } from './store';

/** Brani approvati di default all'import: gli stessi che il gioco usava finora. */
const APPROVED_ON_IMPORT = 40;
const IMPORT_LIMIT = 60;
/** iTunes accetta ~20 richieste al minuto. */
const IMPORT_DELAY = 3500;

const wait = (ms: number) => new Promise((r) => setTimeout(r, ms));

function isAdmin(user: User | null): boolean {
  return Boolean(user && !user.isAnonymous && user.emailVerified && user.email === ADMIN_EMAIL);
}

async function importArtist(name: string): Promise<AdminArtist> {
  let found;
  try {
    found = await fetchArtistTracks(name, IMPORT_LIMIT);
  } catch (err) {
    if (!(err instanceof CatalogError) || err.kind !== 'rate') throw err;
    await wait(60_000);
    found = await fetchArtistTracks(name, IMPORT_LIMIT);
  }
  const tracks: AdminTrack[] = found.map((t, i) => ({ ...t, status: i < APPROVED_ON_IMPORT ? 'approved' : 'rejected' }));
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
        <div className="rounded-2xl bg-surface p-6 text-center ring-1 ring-mg">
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

function Dashboard({ user, onLogout }: { user: User; onLogout: () => void }) {
  const [artists, setArtists] = useState<AdminArtist[] | null>(null);
  const [meta, setMeta] = useState<PublishedMeta | null>(null);
  const [busy, setBusy] = useState<string | null>(null);
  const [message, setMessage] = useState<string | null>(null);
  const [filter, setFilter] = useState('');
  const [open, setOpen] = useState<string | null>(null);
  const [newArtist, setNewArtist] = useState('');
  const stop = useRef(false);

  const reload = useCallback(async () => {
    const [list, m] = await Promise.all([loadArtists(), loadMeta()]);
    setArtists(list);
    setMeta(m);
  }, []);

  useEffect(() => {
    reload().catch((err: unknown) => setMessage(`Errore di caricamento: ${String(err)}`));
  }, [reload]);

  const replace = (next: AdminArtist) => setArtists((list) => list?.map((a) => (a.id === next.id ? next : a)) ?? null);

  const update = async (artist: AdminArtist) => {
    try {
      replace(await saveArtist(artist));
    } catch (err) {
      setMessage(`Salvataggio non riuscito: ${String(err)}`);
    }
  };

  const missing = useMemo(() => {
    const have = new Set(artists?.map((a) => a.id));
    return ARTISTS.filter((name) => !have.has(artistId(name)));
  }, [artists]);

  const runImport = async (names: readonly string[]) => {
    stop.current = false;
    setMessage(null);
    let done = 0;
    for (const name of names) {
      if (stop.current) break;
      setBusy(`Importo ${name}… (${done + 1}/${names.length})`);
      try {
        const saved = await importArtist(name);
        setArtists((list) => [...(list ?? []).filter((a) => a.id !== saved.id), saved].sort((a, b) => a.name.localeCompare(b.name, 'it')));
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
    if (!confirm('Pubblicare il catalogo? I giocatori lo riceveranno entro un\'ora.')) return;
    setBusy('Pubblico…');
    setMessage(null);
    try {
      const result = await publish(artists);
      setMessage(
        `Pubblicati ${result.tracks} brani di ${result.artists} artisti.` +
          (result.today ? ` Canzone di oggi: ${result.today.artist} – ${result.today.title}.` : ''),
      );
      setMeta(await loadMeta());
    } catch (err) {
      setMessage(`Pubblicazione non riuscita: ${err instanceof Error ? err.message : String(err)}`);
    }
    setBusy(null);
  };

  if (!artists) return <p>Caricamento catalogo…</p>;

  const approved = artists.filter((a) => a.enabled).reduce((n, a) => n + a.tracks.filter((t) => t.status === 'approved').length, 0);
  const unpublished = artists.some((a) => a.updatedAt > (meta?.version ?? 0));
  const shown = artists.filter((a) => a.name.toLowerCase().includes(filter.toLowerCase()));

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

      <section className="grid gap-3 rounded-2xl bg-surface p-5 ring-1 ring-mg sm:grid-cols-3">
        <Stat label="Artisti" value={`${artists.filter((a) => a.enabled).length} / ${artists.length}`} />
        <Stat label="Brani approvati" value={String(approved)} />
        <Stat
          label="Ultima pubblicazione"
          value={meta ? new Date(meta.version).toLocaleString('it-IT') : 'mai'}
          note={unpublished ? 'ci sono modifiche non pubblicate' : undefined}
        />
      </section>

      <section className="flex flex-wrap gap-3">
        <button className="btn btn-positive" disabled={Boolean(busy)} onClick={() => void runPublish()}>
          Pubblica
        </button>
        {missing.length > 0 && (
          <button className="btn btn-brand" disabled={Boolean(busy)} onClick={() => void runImport(missing)}>
            Importa da iTunes {missing.length} artisti dell'elenco
          </button>
        )}
        {busy && (
          <button className="btn btn-muted" onClick={() => (stop.current = true)}>
            Interrompi
          </button>
        )}
      </section>
      {busy && <p aria-live="polite">{busy}</p>}
      {message && (
        <p role="status" className="rounded-lg bg-surface px-4 py-3 ring-1 ring-mg">
          {message}
        </p>
      )}

      <section className="grid gap-3">
        <form
          className="flex flex-wrap gap-2"
          onSubmit={(e) => {
            e.preventDefault();
            const name = newArtist.trim();
            if (name.length < 2) return;
            setNewArtist('');
            void runImport([name]);
          }}
        >
          <input
            className="min-w-0 flex-1 rounded-lg bg-surface px-3 py-2 ring-1 ring-mg"
            placeholder="Aggiungi artista (nome esatto su iTunes)"
            value={newArtist}
            onChange={(e) => setNewArtist(e.target.value)}
          />
          <button className="btn btn-brand" disabled={Boolean(busy)}>
            Aggiungi
          </button>
        </form>
        <input
          className="rounded-lg bg-surface px-3 py-2 ring-1 ring-mg"
          placeholder="Filtra artisti…"
          value={filter}
          onChange={(e) => setFilter(e.target.value)}
        />
      </section>

      <ul className="grid gap-2">
        {shown.map((artist) => (
          <ArtistRow
            key={artist.id}
            artist={artist}
            open={open === artist.id}
            onToggleOpen={() => setOpen(open === artist.id ? null : artist.id)}
            onChange={(next) => void update(next)}
          />
        ))}
      </ul>
    </div>
  );
}

function Stat({ label, value, note }: { label: string; value: string; note?: string | undefined }) {
  return (
    <div>
      <div className="text-xs uppercase tracking-wide text-line">{label}</div>
      <div className="text-lg font-bold">{value}</div>
      {note && <div className="text-xs text-amber-400">{note}</div>}
    </div>
  );
}

function ArtistRow({
  artist,
  open,
  onToggleOpen,
  onChange,
}: {
  artist: AdminArtist;
  open: boolean;
  onToggleOpen: () => void;
  onChange: (next: AdminArtist) => void;
}) {
  const approved = artist.tracks.filter((t) => t.status === 'approved').length;
  const setTrack = (id: number, status: AdminTrack['status']) =>
    onChange({ ...artist, tracks: artist.tracks.map((t) => (t.id === id ? { ...t, status } : t)) });

  return (
    <li className={`rounded-xl bg-surface ring-1 ring-mg ${artist.enabled ? '' : 'opacity-60'}`}>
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
          {approved}/{artist.tracks.length} brani
        </span>
      </div>
      {open && (
        <ol className="grid gap-1 border-t border-mg p-3">
          {artist.tracks.map((t, i) => (
            <li key={t.id} className="flex items-center gap-3 text-sm">
              <span className="w-6 text-right text-line">{i + 1}</span>
              <input
                type="checkbox"
                aria-label={`Approvato: ${t.title}`}
                checked={t.status === 'approved'}
                onChange={(e) => setTrack(t.id, e.target.checked ? 'approved' : 'rejected')}
                className="size-4 accent-brand"
              />
              <span className={`flex-1 ${t.status === 'approved' ? '' : 'text-line line-through'}`}>
                {t.title}
                {t.artist !== artist.name && <span className="text-line"> · {t.artist}</span>}
              </span>
              <audio src={t.previewUrl} controls preload="none" className="h-8 w-48" />
            </li>
          ))}
        </ol>
      )}
    </li>
  );
}
