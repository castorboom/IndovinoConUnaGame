import { useCallback, useEffect, useRef, useState } from 'react';
import { parseSnapshot, type ScreenSnapshot } from './logic';
import { publishScreen, useRoomValue } from './room';

/**
 * Collegamento Regia → Schermo. L'istantanea viaggia su tre canali:
 *  - BroadcastChannel: Schermo aperto in un'altra finestra dello stesso browser
 *    (secondo monitor/HDMI, «Trasmetti scheda» di Chrome, AirPlay della finestra);
 *  - Presentation API: Chrome la proietta su un Chromecast (Google Cast);
 *  - database: Schermo su un altro dispositivo, collegato con il codice stanza
 *    (smart TV, oppure l'iPad che si duplica sulla TV con AirPlay).
 */
const CHANNEL = 'icu-screen';

// Tipi minimi della Presentation API (non inclusi in lib.dom).
interface PresentationConnection {
  state: 'connecting' | 'connected' | 'closed' | 'terminated';
  send(message: string): void;
  terminate(): void;
  onconnect: (() => void) | null;
  onclose: (() => void) | null;
  onterminate: (() => void) | null;
  onmessage: ((event: { data: unknown }) => void) | null;
}
interface PresentationRequestCtor {
  new (urls: string[]): { start(): Promise<PresentationConnection> };
}
interface PresentationReceiver {
  connectionList: Promise<{
    connections: PresentationConnection[];
    onconnectionavailable: ((event: { connection: PresentationConnection }) => void) | null;
  }>;
}

/**
 * Brave espone la Presentation API, ma la sua trasmissione su Chromecast passa dal
 * «Media Router» (spento di default) e può far chiudere il browser: lì non la usiamo
 * e proponiamo le alternative (Chrome, finestra + «Trasmetti», Schermo col codice).
 */
export const isBrave = typeof navigator !== 'undefined' && 'brave' in navigator;
const PresentationRequest = isBrave ? undefined : (globalThis as { PresentationRequest?: PresentationRequestCtor }).PresentationRequest;
const receiver = (globalThis.navigator as (Navigator & { presentation?: { receiver?: PresentationReceiver | null } }) | undefined)?.presentation?.receiver;

export const screenPath = (code: string | null) => `/party/screen${code ? `/${code}` : ''}`;

export interface ScreenPublisher {
  /** Avvia la proiezione su Chromecast; null se il browser non la supporta. */
  cast: (() => Promise<void>) | null;
  casting: boolean;
  stopCast: () => void;
  openWindow: () => void;
}

export function useScreenPublisher(snapshot: ScreenSnapshot, code: string | null): ScreenPublisher {
  const json = JSON.stringify(snapshot);
  const latest = useRef(json);
  const channel = useRef<BroadcastChannel | null>(null);
  const connections = useRef<PresentationConnection[]>([]);
  const [casting, setCasting] = useState(false);

  useEffect(() => {
    if (typeof BroadcastChannel === 'undefined') return;
    const bc = new BroadcastChannel(CHANNEL);
    channel.current = bc;
    bc.onmessage = (e: MessageEvent<unknown>) => {
      if (e.data === 'hello') bc.postMessage(latest.current);
    };
    return () => {
      bc.close();
      channel.current = null;
    };
  }, []);

  useEffect(() => {
    latest.current = json;
    channel.current?.postMessage(json);
    for (const c of connections.current) if (c.state === 'connected') c.send(json);
    if (code) publishScreen(code, json).catch(() => undefined);
  }, [json, code]);

  useEffect(
    () => () => {
      for (const c of connections.current) c.terminate();
    },
    [],
  );

  const cast = useCallback(async () => {
    if (!PresentationRequest) return;
    const connection = await new PresentationRequest([new URL(screenPath(code), location.origin).href]).start();
    connections.current.push(connection);
    const refresh = () => {
      connections.current = connections.current.filter((c) => c.state === 'connecting' || c.state === 'connected');
      setCasting(connections.current.length > 0);
    };
    connection.onconnect = () => {
      connection.send(latest.current);
      refresh();
    };
    connection.onclose = refresh;
    connection.onterminate = refresh;
    if (connection.state === 'connected') connection.send(latest.current);
    refresh();
  }, [code]);

  const stopCast = useCallback(() => {
    for (const c of connections.current) c.terminate();
    connections.current = [];
    setCasting(false);
  }, []);

  const openWindow = useCallback(() => {
    window.open(screenPath(code), 'icu-screen', 'noopener=no');
  }, [code]);

  return { cast: PresentationRequest ? cast : null, casting, stopCast, openWindow };
}

/** Lato Schermo: ultima istantanea ricevuta (canali locali, altrimenti database). */
export function useScreenSnapshot(code: string | null): ScreenSnapshot | null {
  const [local, setLocal] = useState<ScreenSnapshot | null>(null);
  const remote = useRoomValue(code, 'screen', parseSnapshot);

  useEffect(() => {
    const accept = (data: unknown) => {
      const snap = parseSnapshot(data);
      if (snap) setLocal(snap);
    };
    let bc: BroadcastChannel | null = null;
    if (typeof BroadcastChannel !== 'undefined') {
      bc = new BroadcastChannel(CHANNEL);
      bc.onmessage = (e: MessageEvent<unknown>) => accept(e.data);
      bc.postMessage('hello');
    }
    let alive = true;
    void receiver?.connectionList.then((list) => {
      if (!alive) return;
      const attach = (c: PresentationConnection) => {
        c.onmessage = (e) => accept(e.data);
      };
      list.connections.forEach(attach);
      list.onconnectionavailable = (e) => attach(e.connection);
    });
    return () => {
      alive = false;
      bc?.close();
    };
  }, []);

  // Se la Regia è collegata direttamente e riguarda questa stanza, ha la precedenza.
  if (local && (!code || !local.code || local.code === code)) return local;
  return remote ?? null;
}
