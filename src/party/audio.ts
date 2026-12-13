import { useCallback, useEffect, useRef, useState } from 'react';
import type { ScreenAudio } from './logic';

export interface HostAudio {
  /** Ascolto corrente (finisce nell'istantanea per lo Schermo). */
  state: ScreenAudio | null;
  /** true se il browser ha bloccato la riproduzione. */
  failed: boolean;
  preload: (src: string) => void;
  play: (src: string, limit: number) => void;
  stop: () => void;
  retry: () => void;
  /** Selettore AirPlay per il solo audio (Safari), se disponibile. */
  airplay: (() => void) | null;
}

type AirPlayAudio = HTMLAudioElement & { webkitShowPlaybackTargetPicker?: () => void };

const hasAirPlay = typeof HTMLMediaElement !== 'undefined' && 'webkitShowPlaybackTargetPicker' in HTMLMediaElement.prototype;

/**
 * Audio della Regia. Con `local` l'audio esce da questo dispositivo, altrimenti
 * si limita a scandire i tempi e sarà lo Schermo collegato a riprodurlo.
 */
export function useHostAudio(local: boolean): HostAudio {
  const elRef = useRef<AirPlayAudio | null>(null);
  const timer = useRef(0);
  const localRef = useRef(local);
  const [state, setState] = useState<ScreenAudio | null>(null);
  const [failed, setFailed] = useState(false);

  const element = useCallback((): AirPlayAudio => (elRef.current ??= new Audio() as AirPlayAudio), []);

  useEffect(() => {
    localRef.current = local;
    if (!local) elRef.current?.pause();
  }, [local]);

  const stop = useCallback(() => {
    clearTimeout(timer.current);
    const el = elRef.current;
    if (el) {
      el.onplaying = null;
      el.pause();
    }
    setState((s) => (s?.playing ? { ...s, playing: false } : s));
  }, []);

  const preload = useCallback(
    (src: string) => {
      if (!localRef.current) return;
      const el = element();
      if (el.src !== src) {
        el.preload = 'auto';
        el.src = src;
        el.load();
      }
    },
    [element],
  );

  const play = useCallback(
    (src: string, limit: number) => {
      clearTimeout(timer.current);
      const id = `${Date.now().toString(36)}${Math.random().toString(36).slice(2, 6)}`;
      if (localRef.current) {
        const el = element();
        if (el.src !== src) el.src = src;
        el.currentTime = 0;
        // Il conto parte quando l'audio suona davvero: 1 secondo deve essere 1 secondo.
        el.onplaying = () => {
          clearTimeout(timer.current);
          timer.current = window.setTimeout(stop, Math.max(0, limit - el.currentTime) * 1000);
        };
        el.play().then(
          () => setFailed(false),
          () => setFailed(true),
        );
        timer.current = window.setTimeout(stop, (limit + 6) * 1000);
      } else {
        timer.current = window.setTimeout(stop, limit * 1000 + 400);
      }
      setState({ id, src, limit, playing: true });
    },
    [element, stop],
  );

  const retry = useCallback(() => {
    elRef.current?.play().then(
      () => setFailed(false),
      () => undefined,
    );
  }, []);

  useEffect(
    () => () => {
      clearTimeout(timer.current);
      elRef.current?.pause();
    },
    [],
  );

  const airplay = hasAirPlay ? () => element().webkitShowPlaybackTargetPicker?.() : null;
  return { state, failed, preload, play, stop, retry, airplay };
}

/** Secondi trascorsi dall'inizio dell'ascolto corrente (0 se fermo). */
export function useElapsed(audio: ScreenAudio | null | undefined): number {
  const id = audio?.playing ? audio.id : null;
  const limit = audio?.limit ?? 0;
  const [tick, setTick] = useState<{ id: string; t: number } | null>(null);
  useEffect(() => {
    if (!id) return;
    const start = performance.now();
    const timer = setInterval(() => {
      const t = Math.min((performance.now() - start) / 1000, limit);
      setTick({ id, t });
      if (t >= limit) clearInterval(timer);
    }, 100);
    return () => clearInterval(timer);
  }, [id, limit]);
  return tick && tick.id === id ? tick.t : 0;
}

/** Audio dello Schermo: riproduce ciò che la Regia comanda, se abilitato. */
export function useScreenAudio(audio: ScreenAudio | undefined, enabled: boolean): { blocked: boolean; unlock: () => void } {
  const elRef = useRef<HTMLAudioElement | null>(null);
  const [blocked, setBlocked] = useState(false);
  const id = audio?.id;
  const src = audio?.src;
  const limit = audio?.limit ?? 0;
  const active = enabled && audio?.playing === true;

  useEffect(() => {
    if (!active || !src) return;
    const el = (elRef.current ??= new Audio());
    if (el.src !== src) el.src = src;
    el.currentTime = 0;
    el.play().then(
      () => setBlocked(false),
      () => setBlocked(true),
    );
    const guard = setInterval(() => {
      if (el.currentTime >= limit) el.pause();
    }, 50);
    return () => {
      clearInterval(guard);
      el.pause();
    };
  }, [active, id, src, limit]);

  const unlock = useCallback(() => {
    const el = (elRef.current ??= new Audio());
    el.play().then(
      () => setBlocked(false),
      () => setBlocked(false),
    );
  }, []);

  return { blocked: blocked && enabled, unlock };
}
