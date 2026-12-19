import { lazy, Suspense } from 'react';
import { CastIcon, PhoneIcon, TvIcon } from '../components/icons';
import { Link } from '../lib/router';
import { cleanCode } from './logic';
import { Notice, Screen } from './ui';

// Importati in modo dinamico: se Firebase non è configurato non viene nemmeno inizializzato.
const Host = lazy(() => import('./Host'));
const Player = lazy(() => import('./Player'));
const ScreenPage = lazy(() => import('./Screen'));

const configured = Boolean(import.meta.env.VITE_FIREBASE_API_KEY && import.meta.env.VITE_FIREBASE_DATABASE_URL);

function Landing() {
  return (
    <Screen back="/">
      <img src="/IndovinoConUna_White.svg" alt="L'Indovino con Una!" width="260" height="56" className="mx-auto h-auto w-64" />
      <h1 className="mt-4 text-center text-3xl font-extrabold">Modalità Party</h1>
      <p className="mt-2 text-center text-line">
        Uno schermo condiviso fa ascoltare la canzone, tutti rispondono dal proprio dispositivo. Vince chi la riconosce
        per primo!
      </p>
      <div className="mt-8 grid gap-4">
        <Link href="/party/host" className="flex items-center gap-4 rounded-xl bg-corallo p-5 text-on-corallo shadow-card transition hover:brightness-110">
          <TvIcon width="44" height="44" className="flex-none" />
          <span>
            <span className="block text-xl font-bold">Ospita una partita</span>
            <span className="block text-sm opacity-90">
              Online a risposta multipla, oppure in presenza con te come presentatore. Si proietta con Cast e AirPlay.
            </span>
          </span>
        </Link>
        <Link href="/party/play" className="flex items-center gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong transition hover:brightness-125">
          <PhoneIcon width="44" height="44" className="flex-none" />
          <span>
            <span className="block text-xl font-bold">Partecipa</span>
            <span className="block text-sm text-line">Inserisci il codice che vedi sullo schermo o inquadra il QR.</span>
          </span>
        </Link>
        <Link href="/party/screen" className="flex items-center gap-4 rounded-2xl bg-surface p-5 ring-1 ring-edge-strong transition hover:brightness-125">
          <CastIcon width="44" height="44" className="flex-none" />
          <span>
            <span className="block text-xl font-bold">Schermo</span>
            <span className="block text-sm text-line">La vista per il pubblico, da aprire sul dispositivo collegato alla TV.</span>
          </span>
        </Link>
      </div>
      <p className="mt-8 text-center text-sm text-line">
        Suggerimento: aggiungi l'app alla schermata Home (su iPad: Condividi → «Aggiungi alla schermata Home») per
        giocare a tutto schermo.
      </p>
      <p className="mt-4 text-center text-sm text-line">
        <Link href="/privacy" className="underline">
          Informativa sulla privacy
        </Link>
      </p>
    </Screen>
  );
}

export default function Party({ path }: { path: string }) {
  const [, , section = '', param = ''] = path.split('/');
  if (!section) return <Landing />;
  // Senza server di gioco restano la Regia in presenza e lo Schermo nella stessa finestra/browser.
  if (!configured && section === 'play') {
    return (
      <Screen>
        <Notice>La modalità online non è configurata: mancano le variabili VITE_FIREBASE_*.</Notice>
      </Screen>
    );
  }
  return (
    <Suspense fallback={<p className="m-6 text-center">Caricamento…</p>}>
      {section === 'host' ? (
        <Host />
      ) : section === 'play' ? (
        <Player initialCode={cleanCode(param)} />
      ) : section === 'screen' ? (
        <ScreenPage initialCode={cleanCode(param)} />
      ) : (
        <Landing />
      )}
    </Suspense>
  );
}
