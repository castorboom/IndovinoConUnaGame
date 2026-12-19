import { useState, type ReactNode } from 'react';
import { Modal } from '../components/Modal';
import { CastIcon, CloseIcon, ExpandIcon } from '../components/icons';
import { readJSON, writeJSON } from '../lib/storage';
import type { ScreenSnapshot } from './logic';
import type { MusicSwitch } from './music';
import { MusicButton } from './MusicButton';
import { toggleFullscreen } from './Screen';
import { isBrave, type ScreenPublisher } from './screenLink';
import { ScreenHeader } from './ScreenView';
import { Notice } from './ui';

const AUDIO_KEY = 'icu:screen-audio';

/** Preferenza: l'audio esce dallo Schermo proiettato invece che dalla Regia. */
export function useScreenAudioSetting(): [boolean, (value: boolean) => void] {
  const [value, setValue] = useState(() => readJSON(AUDIO_KEY, (v): v is boolean => typeof v === 'boolean') ?? false);
  return [
    value,
    (next) => {
      setValue(next);
      writeJSON(AUDIO_KEY, next);
    },
  ];
}

export interface ProjectorProps {
  link: ScreenPublisher;
  code: string | null;
  /** In presenza la stanza nasce solo se serve collegare uno Schermo remoto. */
  onNeedCode?: () => Promise<void>;
  screenAudio: boolean;
  setScreenAudio: (value: boolean) => void;
  airplay: (() => void) | null;
}

function Projector({ link, code, onNeedCode, screenAudio, setScreenAudio, airplay, onClose }: ProjectorProps & { onClose: () => void }) {
  const [message, setMessage] = useState<string | null>(null);
  const [busy, setBusy] = useState(false);

  const cast = async () => {
    setMessage(null);
    try {
      await link.cast?.();
      setScreenAudio(true);
    } catch {
      setMessage('Proiezione annullata o nessun dispositivo Cast trovato.');
    }
  };
  const needCode = async () => {
    setBusy(true);
    setMessage(null);
    try {
      await onNeedCode?.();
    } catch {
      setMessage('Non riesco a creare il codice: serve la connessione al server di gioco.');
    } finally {
      setBusy(false);
    }
  };

  return (
    <Modal title="Proietta sulla TV" onClose={onClose}>
      <div className="space-y-5 text-base">
        <p className="text-sm text-line">
          Sulla TV va mostrato lo <b className="text-fg">Schermo</b> (ciò che vede il pubblico); questo dispositivo
          resta la <b className="text-fg">Regia</b>.
        </p>

        <section className="space-y-2">
          <h3 className="font-bold">Google Cast (Chromecast)</h3>
          {link.cast ? (
            link.casting ? (
              <button type="button" className="btn btn-muted w-full" onClick={link.stopCast}>
                Interrompi la trasmissione
              </button>
            ) : (
              <button type="button" className="btn btn-brand w-full" onClick={cast}>
                Trasmetti lo Schermo
              </button>
            )
          ) : isBrave ? (
            <p className="text-sm text-line">
              Su <b className="text-fg">Brave</b> la trasmissione diretta al Chromecast è instabile e può chiudere il browser,
              quindi qui è disattivata. Usa <b className="text-fg">Chrome</b> come Regia, oppure apri lo Schermo in una nuova
              finestra (qui sotto) e trasmetti quella scheda dal menu di Brave, se hai attivato «Media Router» nelle
              impostazioni.
            </p>
          ) : (
            <p className="text-sm text-line">
              Questo browser non può trasmettere direttamente: usa Chrome, oppure apri lo Schermo in una finestra e
              scegli «Trasmetti» dal menu del browser.
            </p>
          )}
        </section>

        <section className="space-y-2">
          <h3 className="font-bold">Seconda finestra (HDMI, AirPlay da Mac, «Trasmetti scheda»)</h3>
          <button type="button" className="btn btn-muted w-full" onClick={link.openWindow}>
            Apri lo Schermo in una nuova finestra
          </button>
        </section>

        <section className="space-y-2">
          <h3 className="font-bold">Altro dispositivo (smart TV, o iPad duplicato con AirPlay)</h3>
          {code ? (
            <p className="text-sm">
              Apri <b>{location.host}/party/screen</b> e inserisci il codice{' '}
              <b className="text-lg tracking-widest text-brand-light" data-testid="screen-code">
                {code}
              </b>
              . Con AirPlay: apri lo Schermo sull'iPad/iPhone, avvia «Duplica schermo» e usa un altro dispositivo come
              Regia.
            </p>
          ) : onNeedCode ? (
            <button type="button" className="btn btn-muted w-full" onClick={needCode} disabled={busy}>
              {busy ? 'Creo il codice…' : 'Genera un codice per lo Schermo'}
            </button>
          ) : null}
        </section>

        <section className="space-y-2">
          <h3 className="font-bold">Audio</h3>
          <label className="flex cursor-pointer items-center gap-3 text-sm">
            <input type="checkbox" className="h-5 w-5 accent-brand" checked={screenAudio} onChange={(e) => setScreenAudio(e.target.checked)} />
            Fai uscire l'audio dallo Schermo proiettato (e non da questo dispositivo)
          </label>
          {airplay && !screenAudio && (
            <button type="button" className="btn btn-muted w-full" onClick={airplay}>
              Invia l'audio a un dispositivo AirPlay
            </button>
          )}
        </section>

        {message && <Notice>{message}</Notice>}
      </div>
    </Modal>
  );
}

/** Cornice comune delle due Regie: intestazione, proiezione, chiusura. */
export function HostFrame({
  snap,
  wide,
  projector,
  music,
  onClose,
  children,
}: {
  snap: ScreenSnapshot;
  wide: boolean;
  projector: ProjectorProps;
  /** Comando della musica di sottofondo, se esce da questo dispositivo. */
  music: MusicSwitch;
  onClose: () => void;
  children: ReactNode;
}) {
  const [open, setOpen] = useState(false);
  return (
    <div className={`flex min-h-full flex-col ${wide ? 'p-[4vmin]' : 'mx-auto max-w-2xl p-4'}`}>
      <ScreenHeader snap={wide ? snap : null}>
        {!projector.screenAudio && <MusicButton music={music} />}
        <button type="button" className="icon-btn" aria-label="Proietta sulla TV" onClick={() => setOpen(true)}>
          <CastIcon />
        </button>
        <button type="button" className="icon-btn" aria-label="Schermo intero" onClick={toggleFullscreen}>
          <ExpandIcon />
        </button>
        <button type="button" className="icon-btn" aria-label="Chiudi la partita" onClick={onClose}>
          <CloseIcon />
        </button>
      </ScreenHeader>
      {/* La scelta resta memorizzata: senza avviso una Regia muta sembra un guasto. */}
      {projector.screenAudio && (
        <div className="mb-4">
          <Notice>
            L'audio esce dallo Schermo, non da questo dispositivo.{' '}
            <button type="button" className="underline" onClick={() => projector.setScreenAudio(false)}>
              Fallo uscire da qui
            </button>
          </Notice>
        </div>
      )}
      {children}
      {open && <Projector {...projector} onClose={() => setOpen(false)} />}
    </div>
  );
}
