import { useCallback, useEffect, useState } from 'react';
import { HeartIcon, HelpIcon, InfoIcon, PlayIcon, SquareIcon, StatsIcon, StopIcon, UsersIcon, CloseIcon } from '../components/icons';
import { CatalogError, pickTrack, sameSong, trackLabel, type Track } from '../lib/catalog';
import { Link } from '../lib/router';
import { classicFields, recordStats } from '../lib/stats';
import { useClip } from '../lib/useClip';
import {
  addGuess,
  BREAKS,
  currentStep,
  isFinished,
  loadGame,
  loadRecent,
  loadStats,
  MAX_GUESSES,
  newGame,
  recordResult,
  rememberTrack,
  saveGame,
  saveStats,
  shareText,
  type Game,
  type Guess,
  type Stats,
} from './game';
import { About, HowToPlay, StatsModal, Thanks, type ModalName } from './Modals';
import { SongSearch } from './SongSearch';

const WIN_MESSAGES = [
  'Qualcuno ha detto orecchio assoluto?',
  'Wow! Congratulazioni per averla riconosciuta così presto.',
  'Ooooh, sei stato velocissimo!',
  'Ottimo, sei un vero asso delle hit!',
  'E anche questa ce la siamo portata a casa!',
  'Per un pelo… La prossima andrà sicuramente meglio.',
];
const FAIL_MESSAGE = 'Non ti preoccupare, chiedi ai tuoi amici, magari loro la sanno!';
const SONG_LENGTH = BREAKS[BREAKS.length - 1] ?? 30;

const clock = (seconds: number) => `00:${String(Math.floor(seconds)).padStart(2, '0')}`;

function hasPlayed(): boolean {
  try {
    return localStorage.getItem('played') === 'true';
  } catch {
    return false;
  }
}

function Header({ open }: { open: (modal: ModalName) => void }) {
  return (
    <header className="flex-none border-b border-edge-strong">
      <div className="mx-auto flex max-w-screen-md items-center p-2">
        <div className="flex flex-1">
          <button type="button" className="icon-btn" aria-label="Informazioni" onClick={() => open('about')}>
            <InfoIcon />
          </button>
          <button type="button" className="icon-btn text-negative!" aria-label="Contatti" onClick={() => open('thanks')}>
            <HeartIcon />
          </button>
        </div>
        <h1 className="w-40 sm:w-56">
          <img src="/IndovinoConUna_White.svg" alt="L'Indovino con Una!" width="224" height="48" className="h-auto w-full" />
        </h1>
        <div className="flex flex-1 justify-end">
          <button type="button" className="icon-btn" aria-label="Statistiche" onClick={() => open('stats')}>
            <StatsIcon />
          </button>
          <button type="button" className="icon-btn" aria-label="Come giocare" onClick={() => open('howto')}>
            <HelpIcon />
          </button>
        </div>
      </div>
    </header>
  );
}

function GuessRows({ guesses }: { guesses: Guess[] }) {
  return (
    <ol className="space-y-2 p-3" aria-label="Tentativi">
      {Array.from({ length: MAX_GUESSES }, (_, i) => {
        const guess = guesses[i];
        return (
          <li key={i} className="flex min-h-11 items-center gap-2 border border-edge-strong p-2">
            {guess?.kind === 'skip' && (
              <>
                <SquareIcon className="text-edge-strong" />
                <span className="font-bold tracking-widest text-line">SALTATO</span>
              </>
            )}
            {guess?.kind === 'wrong' && (
              <>
                <CloseIcon className="flex-none text-negative" />
                <span className="font-semibold">{guess.label}</span>
              </>
            )}
          </li>
        );
      })}
    </ol>
  );
}

function Progress({ position, step }: { position: number; step: number }) {
  const unlocked = BREAKS[step] ?? SONG_LENGTH;
  return (
    <div className="border-t border-edge-strong">
      <div className="relative mx-auto h-3 max-w-screen-sm overflow-hidden" aria-hidden="true">
        <div className="absolute h-full bg-mg" style={{ width: `${(unlocked / SONG_LENGTH) * 100}%` }} />
        <div className="absolute h-full w-full origin-left bg-positive will-change-transform" style={{ transform: `scaleX(${Math.min(position, unlocked) / SONG_LENGTH})` }} />
        {BREAKS.map((b, i) => (
          <div
            key={b}
            className={`absolute h-full w-px ${i === step ? 'bg-fg' : i > step ? 'bg-mg' : 'bg-bg'}`}
            style={{ left: `${(b / SONG_LENGTH) * 100}%` }}
          />
        ))}
      </div>
    </div>
  );
}

function Controls({ playing, position, limit, toggle, failed }: { playing: boolean; position: number; limit: number; toggle: () => void; failed: boolean }) {
  return (
    <div className="border-t border-edge-strong">
      <div className="mx-auto flex max-w-screen-sm items-center justify-between px-3 py-2">
        <span className="tabular-nums">{clock(position)}</span>
        <button
          type="button"
          onClick={toggle}
          disabled={failed}
          aria-label={playing ? 'Ferma' : 'Avvia'}
          className="flex h-14 w-14 cursor-pointer items-center justify-center rounded-full border-2 border-fg disabled:opacity-40"
        >
          {playing ? <StopIcon /> : <PlayIcon className="ml-0.5" />}
        </button>
        <span className="tabular-nums">{clock(limit)}</span>
      </div>
      {failed && (
        <p className="pb-2 text-center text-sm text-negative" role="alert">
          Anteprima audio non disponibile.
        </p>
      )}
    </div>
  );
}

function Playing({ track, game, onGuess }: { track: Track; game: Game; onGuess: (guess: Guess) => void }) {
  const step = currentStep(game);
  const limit = BREAKS[step] ?? SONG_LENGTH;
  const clip = useClip(track.previewUrl, limit);
  const [selected, setSelected] = useState<Track | null>(null);
  const last = step === MAX_GUESSES - 1;

  const submit = (guess: Guess) => {
    clip.stop();
    setSelected(null);
    onGuess(guess);
  };

  return (
    <>
      <div className="mx-auto w-full max-w-screen-sm flex-grow overflow-auto">
        <GuessRows guesses={game.guesses} />
      </div>
      <Progress position={clip.position} step={step} />
      <Controls playing={clip.playing} position={clip.position} limit={SONG_LENGTH} toggle={clip.toggle} failed={clip.failed} />
      <form
        className="mx-auto w-full max-w-screen-sm p-3 pt-0"
        onSubmit={(e) => {
          e.preventDefault();
          if (!selected) return;
          const label = trackLabel(selected);
          submit(sameSong(selected, track) ? { kind: 'correct', label } : { kind: 'wrong', label });
        }}
      >
        <SongSearch key={game.guesses.length} onSelect={setSelected} />
        <div className="flex justify-between pt-3">
          <button type="button" className="btn btn-muted" onClick={() => submit({ kind: 'skip' })}>
            {last ? 'Non la so' : 'Salta'}
          </button>
          <button type="submit" className="btn btn-brand" disabled={!selected}>
            Conferma
          </button>
        </div>
      </form>
    </>
  );
}

function Result({ track, game, onAnother }: { track: Track; game: Game; onAnother: () => void }) {
  const clip = useClip(track.previewUrl, SONG_LENGTH);
  const [copied, setCopied] = useState(false);
  const wonAt = game.guesses.findIndex((g) => g.kind === 'correct');
  const text = shareText(game);

  const share = async () => {
    try {
      if (navigator.share && matchMedia('(pointer: coarse)').matches) {
        await navigator.share({ text });
        return;
      }
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setTimeout(() => setCopied(false), 2000);
    } catch {
      /* condivisione annullata */
    }
  };

  const tweet = `https://twitter.com/intent/tweet?text=${encodeURIComponent(text)}`;
  const spotify = `https://open.spotify.com/search/${encodeURIComponent(`${track.artist} ${track.title}`)}`;

  return (
    <>
      <div className="mx-auto w-full max-w-screen-sm flex-grow overflow-auto p-3 text-center">
        <div className="flex items-center gap-4 rounded-xl bg-surface p-3 text-left">
          {track.artwork && (
            <img src={track.artwork} alt="" width="112" height="112" referrerPolicy="no-referrer" className="h-28 w-28 flex-none rounded-lg" />
          )}
          <div className="min-w-0">
            <p className="text-xl font-bold">{track.title}</p>
            <p className="text-line">{track.artist}</p>
            <p className="mt-2 flex flex-wrap gap-x-4 gap-y-1 text-sm">
              {track.url && (
                <a href={track.url} target="_blank" rel="noopener noreferrer" className="text-brand-light underline">
                  Apple Music
                </a>
              )}
              <a href={spotify} target="_blank" rel="noopener noreferrer" className="text-brand-light underline">
                Cerca su Spotify
              </a>
            </p>
          </div>
        </div>

        <div className="my-4 flex justify-center gap-1" aria-hidden="true">
          {Array.from({ length: MAX_GUESSES }, (_, i) => {
            const g = game.guesses[i];
            const color = !g ? 'bg-fg' : g.kind === 'skip' ? 'bg-mg' : g.kind === 'correct' ? 'bg-positive' : 'bg-negative';
            return <span key={i} className={`h-1 w-4 ${color}`} />;
          })}
        </div>
        <p className="text-lg text-line">{wonAt >= 0 ? WIN_MESSAGES[wonAt] : FAIL_MESSAGE}</p>

        <div className="mt-5 flex flex-col items-center gap-3">
          <button type="button" className="btn btn-positive rounded-full!" onClick={share}>
            {copied ? 'Copiato' : 'Condividi il risultato'}
          </button>
          <a className="btn btn-muted" href={tweet} target="_blank" rel="noopener noreferrer">
            Condividi su X
          </a>
          <button type="button" className="btn btn-muted rounded-full!" onClick={onAnother}>
            Un'altra canzone
          </button>
          <Link href="/party" className="btn btn-brand rounded-full!">
            <UsersIcon width="18" height="18" /> Sfida gli amici in Party
          </Link>
        </div>
      </div>
      <Controls playing={clip.playing} position={clip.position} limit={SONG_LENGTH} toggle={clip.toggle} failed={clip.failed} />
    </>
  );
}

type Loaded = { key: string; attempt: number } & ({ track: Track } | { error: CatalogError['kind'] });

export default function ClassicGame() {
  const [game, setGame] = useState<Game>(loadGame);
  const [stats, setStats] = useState<Stats>(loadStats);
  const [modal, setModal] = useState<ModalName | null>(() => (hasPlayed() ? null : 'howto'));
  const [attempt, setAttempt] = useState(0);
  const [loaded, setLoaded] = useState<Loaded | null>(null);

  useEffect(() => {
    const ctrl = new AbortController();
    pickTrack(game.key, ctrl.signal, loadRecent()).then(
      (track) => {
        rememberTrack(track.id);
        setLoaded({ key: game.key, attempt, track });
      },
      (err: unknown) => {
        if (ctrl.signal.aborted) return;
        setLoaded({ key: game.key, attempt, error: err instanceof CatalogError ? err.kind : 'network' });
      },
    );
    return () => ctrl.abort();
  }, [game.key, attempt]);

  const current = loaded && loaded.key === game.key && loaded.attempt === attempt ? loaded : null;

  const onGuess = (guess: Guess) => {
    const next = addGuess(game, guess);
    if (next === game) return;
    setGame(next);
    saveGame(next);
    if (isFinished(next)) {
      if (current && 'track' in current) recordStats(current.track.id, classicFields(next.guesses.findIndex((g) => g.kind === 'correct')));
      const updated = recordResult(stats, next);
      setStats(updated);
      saveStats(updated);
    }
  };

  const closeModal = useCallback(() => {
    setModal(null);
    try {
      localStorage.setItem('played', 'true');
    } catch {
      /* ignore */
    }
  }, []);

  return (
    <div className="flex h-full flex-col">
      <Header open={setModal} />
      <nav className="flex-none bg-surface text-center text-sm">
        <Link href="/party" className="inline-flex items-center gap-2 px-3 py-2 font-semibold text-brand-light">
          <UsersIcon width="18" height="18" /> Novità: modalità Party su TV e iPad
        </Link>
      </nav>

      {!current && (
        <p className="m-6 text-center" role="status">
          Caricamento…
        </p>
      )}
      {current && 'error' in current && (
        <div className="m-6 space-y-4 text-center" role="alert">
          <p>
            {current.error === 'rate'
              ? 'Troppe richieste al catalogo musicale: riprova tra un minuto.'
              : 'Non riesco a caricare la canzone: controlla la connessione.'}
          </p>
          <button type="button" className="btn btn-brand" onClick={() => setAttempt((n) => n + 1)}>
            Riprova
          </button>
        </div>
      )}
      {current &&
        'track' in current &&
        (isFinished(game) ? (
          <Result
            key={game.key}
            track={current.track}
            game={game}
            onAnother={() => {
              const next = newGame();
              saveGame(next);
              setGame(next);
            }}
          />
        ) : (
          <Playing key={game.key} track={current.track} game={game} onGuess={onGuess} />
        ))}

      {modal === 'howto' && <HowToPlay onClose={closeModal} />}
      {modal === 'stats' && <StatsModal stats={stats} onClose={closeModal} />}
      {modal === 'about' && <About onClose={closeModal} />}
      {modal === 'thanks' && <Thanks onClose={closeModal} />}
    </div>
  );
}
