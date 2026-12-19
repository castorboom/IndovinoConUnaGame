import { useEffect, useState, type FormEvent } from 'react';
import { ExpandIcon, VolumeIcon } from '../components/icons';
import { navigate } from '../lib/router';
import { useScreenAudio } from './audio';
import { firebaseConfigured } from './firebase';
import { cleanCode, CODE_LENGTH } from './logic';
import { musicFor, useMusic } from './music';
import { MusicButton } from './MusicButton';
import { signIn } from './room';
import { useScreenSnapshot } from './screenLink';
import { useWakeLock } from './useWakeLock';
import { ScreenHeader, ScreenView } from './ScreenView';

export function toggleFullscreen(): void {
  if (document.fullscreenElement) void document.exitFullscreen();
  else void document.documentElement.requestFullscreen?.().catch(() => undefined);
}

/**
 * Lo Schermo è la vista per il pubblico: è questa che va proiettata
 * (Chromecast, AirPlay, HDMI, browser della smart TV). Non mostra mai i comandi
 * né la risposta esatta: quelli restano sulla Regia.
 */
export default function Screen({ initialCode }: { initialCode: string }) {
  const [signedIn, setSignedIn] = useState(false);
  const [input, setInput] = useState('');
  const code = initialCode.length === CODE_LENGTH ? initialCode : null;

  useEffect(() => {
    if (!code || !firebaseConfigured) return;
    let alive = true;
    signIn().then(
      () => alive && setSignedIn(true),
      () => undefined,
    );
    return () => {
      alive = false;
    };
  }, [code]);

  const snap = useScreenSnapshot(signedIn ? code : null);
  const audio = useScreenAudio(snap?.audio, snap?.screenAudio === true);
  const music = useMusic(snap?.screenAudio ? musicFor(snap.phase) : null);
  useWakeLock(snap !== null);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (input.length === CODE_LENGTH) navigate(`/party/screen/${input}`);
  };

  return (
    <div className="flex min-h-full flex-col p-[4vmin]">
      <ScreenHeader snap={snap}>
        {snap?.screenAudio && <MusicButton music={music} />}
        <button type="button" className="icon-btn" aria-label="Schermo intero" onClick={toggleFullscreen}>
          <ExpandIcon />
        </button>
      </ScreenHeader>
      {snap ? (
        <ScreenView snap={snap} />
      ) : (
        <div className="m-auto flex max-w-xl flex-col items-center gap-5 text-center">
          <h1 className="text-4xl font-black">Schermo</h1>
          <p className="text-xl text-line" role="status">
            {code ? 'In attesa della Regia…' : 'Questa pagina è ciò che il pubblico vede: proiettala sulla TV e avvia la partita dalla Regia.'}
          </p>
          {!code && firebaseConfigured && (
            <form onSubmit={submit} className="flex items-center gap-3">
              <input
                value={input}
                onChange={(e) => setInput(cleanCode(e.target.value))}
                placeholder="CODICE"
                aria-label="Codice della stanza"
                autoCapitalize="characters"
                autoComplete="off"
                spellCheck={false}
                className="w-48 rounded-xl border border-edge-strong bg-surface px-4 py-3 text-center text-2xl font-black tracking-[0.3em] uppercase"
              />
              <button type="submit" className="btn btn-brand py-4!" disabled={input.length !== CODE_LENGTH}>
                Collega
              </button>
            </form>
          )}
        </div>
      )}
      {audio.blocked && (
        <button
          type="button"
          onClick={audio.unlock}
          className="fixed inset-x-0 bottom-0 flex cursor-pointer items-center justify-center gap-3 bg-acqua p-4 text-center text-xl font-bold text-on-acqua"
          autoFocus
        >
          <VolumeIcon className="flex-none" />
          Tocca qui (o premi OK) per attivare l'audio su questo schermo
        </button>
      )}
    </div>
  );
}
