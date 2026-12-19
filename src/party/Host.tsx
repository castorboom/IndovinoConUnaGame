import { useEffect, useState } from 'react';
import { PhoneIcon, UsersIcon } from '../components/icons';
import { readJSON, remove } from '../lib/storage';
import { AUTOPLAY_SECONDS, loadAutoplay, saveAutoplay } from './autoplay';
import { firebaseConfigured } from './firebase';
import HostOffline, { isOfflineSave, OFFLINE_KEY, PlayerEditor, type OfflinePlayer, type OfflineSave } from './HostOffline';
import HostOnline, { isOnlineSave, ONLINE_KEY, type OnlineSave } from './HostOnline';
import { AVATARS, cleanName, MIN_ROUNDS, ROUND_CHOICES, type PartyMode } from './logic';
import { createRoom, isHostOf, joinRoom, signIn } from './room';
import { RoundPicker } from './RoundPicker';
import { clampRounds, keepExisting, loadLastTags, maxRounds, saveLastTags, TagPicker, useGameTags } from './TagPicker';
import { Notice, Screen } from './ui';

type Session = { mode: 'online'; save: OnlineSave } | { mode: 'offline'; save: OfflineSave };

function Setup({ uid, onStart }: { uid: string | null; onStart: (session: Session) => void }) {
  const [mode, setMode] = useState<PartyMode | null>(null);
  const [rounds, setRounds] = useState<number>(ROUND_CHOICES[1]);
  const [autoplay, setAutoplay] = useState(loadAutoplay);
  const [name, setName] = useState('');
  const [players, setPlayers] = useState<OfflinePlayer[]>([]);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const { index: tagIndex, ready: tagsReady } = useGameTags();
  const [pickedTags, setPickedTags] = useState<string[] | null>(null);
  // Si parte dall'ultima scelta, se quei tag esistono ancora nel catalogo.
  const tags = pickedTags ?? keepExisting(loadLastTags(), tagIndex.tags);
  const usesTags = tagIndex.tags.length > 0;
  const most = maxRounds(tagIndex, tags);
  const effectiveRounds = clampRounds(rounds, most);
  const canStart = tagsReady && most >= MIN_ROUNDS;
  const remember = () => usesTags && saveLastTags(tags);

  const createOnline = async () => {
    if (!uid) return;
    setBusy(true);
    setError(null);
    try {
      const code = await createRoom(uid, effectiveRounds);
      const nick = cleanName(name);
      if (nick) await joinRoom(code, uid, nick, AVATARS[Math.floor(Math.random() * AVATARS.length)] ?? '🎤');
      remember();
      saveAutoplay(autoplay);
      onStart({
        mode: 'online',
        save: { code, total: effectiveRounds, rounds: [], index: 0, phase: 'lobby', scores: {}, plays: Boolean(nick), tags: usesTags ? tags : [], autoplay },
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
      <RoundPicker value={effectiveRounds} max={most} onChange={setRounds} />
      {usesTags && most < 30 && (
        <p className="mt-3 text-center text-sm text-corallo">
          {tags.length
            ? most >= MIN_ROUNDS
              ? `Con questi album ci sono ${tagIndex.count(tags)} brani: al massimo ${most} canzoni per partita.`
              : `Con questi tag ci sono solo ${tagIndex.count(tags)} brani: aggiungi altri album.`
            : `Nel catalogo ci sono ${tagIndex.total} brani: ${most >= MIN_ROUNDS ? `al massimo ${most} canzoni per partita` : `ne servono almeno ${MIN_ROUNDS}`}.`}
        </p>
      )}
    </fieldset>
  );

  const tagPicker = usesTags && <TagPicker index={tagIndex} selected={tags} onChange={setPickedTags} />;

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
            className="flex cursor-pointer items-center gap-4 rounded-xl bg-viola-soft p-5 text-left shadow-card ring-2 ring-viola transition hover:brightness-110 disabled:cursor-not-allowed disabled:opacity-40"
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
            className="flex cursor-pointer items-center gap-4 rounded-2xl bg-surface p-5 text-left ring-1 ring-edge-strong transition hover:brightness-125"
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
        {tagPicker}
        {roundsPicker}
        {mode === 'online' && (
          <label className="flex cursor-pointer items-center justify-center gap-3">
            <input type="checkbox" className="h-5 w-5 accent-brand" checked={autoplay} onChange={(e) => setAutoplay(e.target.checked)} />
            Autoplay: dopo {AUTOPLAY_SECONDS} secondi parte la canzone successiva
          </label>
        )}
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
              className="rounded-xl border border-edge-strong bg-surface px-4 py-3 text-lg"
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
          <button type="button" className="btn btn-brand py-4! text-lg!" onClick={createOnline} disabled={busy || !canStart}>
            {busy ? 'Creo la stanza…' : 'Crea la stanza'}
          </button>
        ) : (
          <button
            type="button"
            className="btn btn-brand py-4! text-lg!"
            disabled={!players.length || !canStart}
            onClick={() => {
              remember();
              onStart({
                mode: 'offline',
                save: { total: effectiveRounds, rounds: [], index: 0, phase: 'lobby', step: 0, players, winner: null, code: null, tags: usesTags ? tags : [] },
              });
            }}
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
