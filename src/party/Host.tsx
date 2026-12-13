import { useEffect, useState } from 'react';
import { PhoneIcon, UsersIcon } from '../components/icons';
import { gameThemes, type GameTheme } from '../lib/catalog';
import { readJSON, remove } from '../lib/storage';
import { firebaseConfigured } from './firebase';
import HostOffline, { isOfflineSave, OFFLINE_KEY, PlayerEditor, type OfflinePlayer, type OfflineSave } from './HostOffline';
import HostOnline, { isOnlineSave, ONLINE_KEY, type OnlineSave } from './HostOnline';
import { AVATARS, cleanName, ROUND_CHOICES, type PartyMode } from './logic';
import { createRoom, isHostOf, joinRoom, signIn } from './room';
import { Notice, Screen } from './ui';

type Session = { mode: 'online'; save: OnlineSave } | { mode: 'offline'; save: OfflineSave };

function Setup({ uid, onStart }: { uid: string | null; onStart: (session: Session) => void }) {
  const [mode, setMode] = useState<PartyMode | null>(null);
  const [rounds, setRounds] = useState<number>(ROUND_CHOICES[1]);
  const [name, setName] = useState('');
  const [players, setPlayers] = useState<OfflinePlayer[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [themes, setThemes] = useState<GameTheme[]>([]);
  const [theme, setTheme] = useState<string | null>(null);

  useEffect(() => {
    const ctrl = new AbortController();
    gameThemes(ctrl.signal).then(setThemes, () => setThemes([]));
    return () => ctrl.abort();
  }, []);

  const chosen = themes.find((t) => t.name === theme) ?? null;
  const allowed: number[] = ROUND_CHOICES.filter((n) => !chosen || n <= chosen.count);
  const effectiveRounds = allowed.includes(rounds) ? rounds : (allowed[allowed.length - 1] ?? ROUND_CHOICES[0]);
  const pickTheme = (name: string | null) => setTheme(name);

  const createOnline = async () => {
    if (!uid) return;
    setBusy(true);
    setError(null);
    try {
      const code = await createRoom(uid, effectiveRounds);
      const nick = cleanName(name);
      if (nick) await joinRoom(code, uid, nick, AVATARS[Math.floor(Math.random() * AVATARS.length)] ?? '🎤');
      onStart({
        mode: 'online',
        save: { code, total: effectiveRounds, rounds: [], index: 0, phase: 'lobby', scores: {}, plays: Boolean(nick), theme },
      });
    } catch {
      setError('Non riesco a creare la stanza. Riprova tra poco.');
    } finally {
      setBusy(false);
    }
  };

  const roundsPicker = (
    <fieldset>
      <legend className="mb-3 text-center text-sm font-semibold tracking-widest text-line uppercase">Quante canzoni?</legend>
      <div className="flex justify-center gap-3">
        {ROUND_CHOICES.map((n) => (
          <button
            key={n}
            type="button"
            aria-pressed={n === effectiveRounds}
            disabled={!allowed.includes(n)}
            onClick={() => setRounds(n)}
            className={`h-16 w-16 cursor-pointer rounded-2xl text-2xl font-black disabled:cursor-not-allowed disabled:opacity-35 ${n === effectiveRounds ? 'bg-brand ring-2 ring-white' : 'bg-surface'}`}
          >
            {n}
          </button>
        ))}
      </div>
      {chosen && chosen.count < (ROUND_CHOICES[ROUND_CHOICES.length - 1] ?? 15) && (
        <p className="mt-3 text-center text-sm text-amber-400">
          Il tema «{chosen.name}» ha {chosen.count} brani: al massimo {allowed[allowed.length - 1]} canzoni per partita.
        </p>
      )}
    </fieldset>
  );

  const years = (t: GameTheme) => (t.from && t.to ? (t.from === t.to ? ` · ${t.from}` : ` · ${t.from}–${t.to}`) : '');
  const themeCard = (selected: boolean) =>
    `min-h-23 cursor-pointer rounded-2xl p-3.5 text-left transition ${selected ? 'bg-brand ring-2 ring-white' : 'bg-surface ring-1 ring-mg hover:brightness-125'}`;
  const themePicker = themes.length > 0 && (
    <fieldset>
      <legend className="mb-3 w-full text-center text-sm font-semibold tracking-widest text-line uppercase">Che musica?</legend>
      <div className="grid grid-cols-2 gap-3">
        <button type="button" aria-pressed={theme === null} onClick={() => pickTheme(null)} className={themeCard(theme === null)}>
          <span className="block text-lg leading-tight font-bold">Tutte le canzoni</span>
          <span className="mt-1 block text-sm opacity-85">L'intero catalogo</span>
        </button>
        {themes.map((t) => (
          <button key={t.name} type="button" aria-pressed={theme === t.name} onClick={() => pickTheme(t.name)} className={themeCard(theme === t.name)}>
            <span className="block text-lg leading-tight font-bold">{t.name}</span>
            <span className="mt-1 block text-sm opacity-85">
              {t.count} brani{years(t)}
            </span>
          </button>
        ))}
      </div>
    </fieldset>
  );

  if (!mode) {
    return (
      <Screen>
        <h1 className="text-center text-3xl font-extrabold">Ospita una partita</h1>
        <p className="mt-2 text-center text-line">Come volete giocare?</p>
        <div className="mt-8 grid gap-4">
          <button
            type="button"
            disabled={!uid}
            onClick={() => setMode('online')}
            className="flex cursor-pointer items-center gap-4 rounded-2xl bg-brand p-5 text-left transition hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-40"
            autoFocus
          >
            <PhoneIcon width="44" height="44" className="flex-none" />
            <span>
              <span className="block text-xl font-bold">Online</span>
              <span className="block text-sm opacity-90">
                Risposta multipla: ognuno risponde dal proprio dispositivo, anche tu se vuoi. Vince il più veloce.
              </span>
            </span>
          </button>
          <button
            type="button"
            onClick={() => setMode('offline')}
            className="flex cursor-pointer items-center gap-4 rounded-2xl bg-surface p-5 text-left ring-1 ring-mg transition hover:brightness-125"
          >
            <UsersIcon width="44" height="44" className="flex-none" />
            <span>
              <span className="block text-xl font-bold">In presenza</span>
              <span className="block text-sm text-line">
                Fai tu il presentatore: fai ascoltare il brano un pezzo alla volta, vedi la risposta esatta e assegni i
                punti. Nessun telefono per i giocatori.
              </span>
            </span>
          </button>
        </div>
        {!uid && (
          <p className="mt-4 text-center text-sm text-line">
            {firebaseConfigured ? 'Server di gioco non raggiungibile: ' : 'Server di gioco non configurato: '}è disponibile solo
            la modalità in presenza.
          </p>
        )}
      </Screen>
    );
  }

  return (
    <Screen>
      <h1 className="text-center text-3xl font-extrabold">{mode === 'online' ? 'Partita online' : 'Partita in presenza'}</h1>
      <div className="mt-8 flex flex-col gap-7">
        {themePicker}
        {roundsPicker}
        {mode === 'online' ? (
          <label className="flex flex-col gap-2">
            <span className="text-sm font-semibold tracking-widest text-line uppercase">Giochi anche tu? (facoltativo)</span>
            <input
              value={name}
              onChange={(e) => setName(e.target.value.slice(0, 16))}
              maxLength={16}
              placeholder="Il tuo nome, se vuoi rispondere da qui"
              aria-label="Il tuo nome, se giochi anche tu"
              autoComplete="nickname"
              className="rounded-xl border border-mg bg-surface px-4 py-3 text-lg"
            />
          </label>
        ) : (
          <div>
            <p className="mb-3 text-sm font-semibold tracking-widest text-line uppercase">Giocatori o squadre</p>
            <PlayerEditor players={players} onChange={setPlayers} />
          </div>
        )}
        {error && <Notice>{error}</Notice>}
        {mode === 'online' ? (
          <button type="button" className="btn btn-brand py-4! text-lg!" onClick={createOnline} disabled={busy}>
            {busy ? 'Creo la stanza…' : 'Crea la stanza'}
          </button>
        ) : (
          <button
            type="button"
            className="btn btn-brand py-4! text-lg!"
            disabled={!players.length}
            onClick={() =>
              onStart({
                mode: 'offline',
                save: { total: effectiveRounds, rounds: [], index: 0, phase: 'lobby', step: 0, players, winner: null, code: null, theme },
              })
            }
          >
            Avanti
          </button>
        )}
        <button type="button" className="text-sm text-line underline" onClick={() => setMode(null)}>
          Cambia modalità
        </button>
      </div>
    </Screen>
  );
}

/** Regia: il dispositivo dell'host. Sceglie la modalità e riprende le partite in corso. */
export default function Host() {
  const [uid, setUid] = useState<string | null>(null);
  const [session, setSession] = useState<Session | null>(null);
  const [booted, setBooted] = useState(false);

  useEffect(() => {
    let alive = true;
    (async () => {
      let id: string | null = null;
      try {
        if (firebaseConfigured) id = await signIn();
      } catch {
        id = null; // resta disponibile la modalità in presenza
      }
      const online = readJSON(ONLINE_KEY, isOnlineSave);
      const onlineOk = online && id ? await isHostOf(online.code, id) : false;
      if (online && !onlineOk && id) remove(ONLINE_KEY);
      const offline = readJSON(OFFLINE_KEY, isOfflineSave);
      if (!alive) return;
      setUid(id);
      if (online && onlineOk) setSession({ mode: 'online', save: online });
      else if (offline) setSession({ mode: 'offline', save: offline });
      setBooted(true);
    })();
    return () => {
      alive = false;
    };
  }, []);

  if (!booted) return <p className="m-6 text-center">Mi collego…</p>;
  if (!session) return <Setup uid={uid} onStart={setSession} />;
  if (session.mode === 'online' && uid) return <HostOnline uid={uid} initial={session.save} onExit={() => setSession(null)} />;
  if (session.mode === 'offline') return <HostOffline initial={session.save} onExit={() => setSession(null)} />;
  return <Setup uid={uid} onStart={setSession} />;
}
