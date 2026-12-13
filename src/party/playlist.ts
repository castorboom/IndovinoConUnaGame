import { useEffect, useState } from 'react';
import { CatalogError, gameArtists, themePools, tracksByArtist, type Track } from '../lib/catalog';
import { shuffle } from '../lib/rng';
import { buildRounds, type Round } from './logic';

async function prepareRounds(
  total: number,
  signal: AbortSignal,
  onProgress: (done: number, all: number) => void,
  theme: string | null,
): Promise<Round[]> {
  // Col catalogo pubblicato è tutto già in memoria: niente richieste a iTunes.
  const published = await themePools(theme, signal);
  if (published) {
    const pools = shuffle(published.pools);
    return buildRounds(pools, total, Math.random, published.all);
  }
  const artists = shuffle(await gameArtists(signal)).slice(0, total + 2);
  const pools: Track[][] = [];
  let failure: unknown;
  for (const [i, artist] of artists.entries()) {
    try {
      pools.push(await tracksByArtist(artist, signal));
    } catch (err) {
      if (signal.aborted || !(err instanceof CatalogError)) throw err;
      failure = err;
      break; // usiamo ciò che abbiamo già scaricato
    }
    onProgress(i + 1, artists.length);
  }
  try {
    return buildRounds(pools, total);
  } catch (err) {
    throw failure ?? err;
  }
}

export interface PlaylistStatus {
  progress: string | null;
  error: string | null;
  retry: () => void;
}

/**
 * Prepara la playlist mentre si è in sala d'attesa, così «Inizia» può far
 * partire subito l'audio dentro il gesto dell'utente (regole di autoplay).
 */
export function usePlaylist(needed: boolean, total: number, onReady: (rounds: Round[]) => void, theme: string | null = null): PlaylistStatus {
  const [progress, setProgress] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [attempt, setAttempt] = useState(0);

  useEffect(() => {
    if (!needed) return;
    const ctrl = new AbortController();
    prepareRounds(total, ctrl.signal, (done, all) => setProgress(`Preparo la playlist… ${done}/${all}`), theme).then(
      (rounds) => {
        setProgress(null);
        setError(null);
        onReady(rounds);
      },
      (err: unknown) => {
        if (ctrl.signal.aborted) return;
        setProgress(null);
        setError(
          err instanceof CatalogError && err.kind === 'rate'
            ? 'Il catalogo musicale ha ricevuto troppe richieste: attendi un minuto e riprova.'
            : 'Non riesco a scaricare le canzoni: controlla la connessione e riprova.',
        );
      },
    );
    return () => ctrl.abort();
    // onReady è volutamente escluso: conta solo quando serve una nuova playlist.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [needed, total, attempt, theme]);

  return { progress: needed ? progress : null, error: needed ? error : null, retry: () => setAttempt((n) => n + 1) };
}
