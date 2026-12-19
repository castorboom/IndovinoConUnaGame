import { useEffect, useRef, useState } from 'react';
import { readJSON, writeJSON } from '../lib/storage';

export const AUTOPLAY_SECONDS = 5;
const KEY = 'icu:autoplay';

/** Ultima scelta, riproposta alla partita successiva. */
export const loadAutoplay = (): boolean => readJSON(KEY, (v): v is boolean => typeof v === 'boolean') ?? false;
export const saveAutoplay = (on: boolean): void => writeJSON(KEY, on);

/** Con `step` non null conta alla rovescia e poi chiama `onDone` una volta sola; ogni `step` nuovo riparte da capo. */
export function useCountdown(step: string | null, onDone: () => void): number | null {
  const [left, setLeft] = useState<{ step: string; seconds: number } | null>(null);
  const done = useRef(onDone);
  useEffect(() => {
    done.current = onDone;
  });
  useEffect(() => {
    if (!step) return;
    const end = Date.now() + AUTOPLAY_SECONDS * 1000;
    const timer = setInterval(() => {
      const seconds = Math.ceil((end - Date.now()) / 1000);
      if (seconds > 0) return setLeft({ step, seconds });
      clearInterval(timer);
      done.current();
    }, 200);
    return () => clearInterval(timer);
  }, [step]);
  if (!step) return null;
  return left?.step === step ? left.seconds : AUTOPLAY_SECONDS;
}
