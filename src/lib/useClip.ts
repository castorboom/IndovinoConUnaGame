import { useCallback, useEffect, useRef, useState } from 'react';

export interface Clip {
  playing: boolean;
  /** Posizione in secondi. */
  position: number;
  failed: boolean;
  toggle: () => void;
  stop: () => void;
}

/** Riproduce i primi `limit` secondi di un'anteprima audio. */
export function useClip(src: string, limit: number): Clip {
  const audioRef = useRef<HTMLAudioElement | null>(null);
  const limitRef = useRef(limit);
  const [playing, setPlaying] = useState(false);
  const [position, setPosition] = useState(0);
  const [failed, setFailed] = useState(false);

  useEffect(() => {
    limitRef.current = limit;
  }, [limit]);

  useEffect(() => {
    const audio = new Audio();
    audio.preload = 'auto';
    audio.src = src;
    audioRef.current = audio;
    let frame = 0;

    const rewind = () => {
      audio.pause();
      audio.currentTime = 0;
      setPosition(0);
    };
    const tick = () => {
      if (audio.currentTime >= limitRef.current) rewind();
      else {
        setPosition(audio.currentTime);
        frame = requestAnimationFrame(tick);
      }
    };
    const onPlay = () => {
      setPlaying(true);
      frame = requestAnimationFrame(tick);
    };
    const onPause = () => {
      setPlaying(false);
      cancelAnimationFrame(frame);
    };
    const onEnded = () => rewind();
    const onError = () => setFailed(true);

    audio.addEventListener('play', onPlay);
    audio.addEventListener('pause', onPause);
    audio.addEventListener('ended', onEnded);
    audio.addEventListener('error', onError);
    return () => {
      cancelAnimationFrame(frame);
      audio.pause();
      audio.removeEventListener('play', onPlay);
      audio.removeEventListener('pause', onPause);
      audio.removeEventListener('ended', onEnded);
      audio.removeEventListener('error', onError);
      audio.removeAttribute('src');
      audio.load();
      audioRef.current = null;
    };
  }, [src]);

  const stop = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    audio.pause();
    audio.currentTime = 0;
    setPosition(0);
  }, []);

  const toggle = useCallback(() => {
    const audio = audioRef.current;
    if (!audio) return;
    if (audio.paused) {
      audio.currentTime = 0;
      audio.play().catch(() => setFailed(true));
    } else {
      stop();
    }
  }, [stop]);

  return { playing, position, failed, toggle, stop };
}
