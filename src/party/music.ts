import { useEffect, useRef, useState } from 'react';
import { shuffle } from '../lib/rng';
import { readJSON, writeJSON } from '../lib/storage';
import type { Phase } from './logic';
import attesa1 from './music/attesa1.m4a';
import attesa2 from './music/attesa2.m4a';
import finale1 from './music/classificafinale1.m4a';
import finale2 from './music/classificafinale2.m4a';
import finale3 from './music/classificafinale3.m4a';

/**
 * Musica di sottofondo. I file sono già registrati al 65% del volume delle canzoni:
 * su iPhone un sito non può abbassare il volume di un audio.
 */
const TRACKS = { waiting: [attesa1, attesa2], final: [finale1, finale2, finale3] };
export type Music = keyof typeof TRACKS;

/** Durante le domande e le rivelazioni si sente solo la canzone. */
export const musicFor = (phase: Phase | undefined): Music | null => (phase === 'lobby' ? 'waiting' : phase === 'final' ? 'final' : null);

const OFF_KEY = 'icu:music-off';
const isBoolean = (v: unknown): v is boolean => typeof v === 'boolean';
const GESTURES = ['pointerdown', 'keydown'] as const;

/** Un solo elemento audio, riusato: Safari autorizza l'elemento partito con un tocco, non la pagina. */
class MusicPlayer {
  private el = new Audio();
  private queue: string[] = [];
  private wanted = false;
  private fading = 0;

  constructor() {
    this.el.onended = () => this.next();
    document.addEventListener('visibilitychange', this.refresh);
  }

  play(music: Music | null): void {
    clearInterval(this.fading);
    this.wanted = music !== null;
    this.forget();
    if (music) {
      this.el.volume = 1;
      this.queue = shuffle(TRACKS[music]);
      this.next();
      return;
    }
    this.fading = window.setInterval(() => {
      this.el.volume = Math.max(0, this.el.volume - 0.1);
      if (this.el.volume < 0.05) this.halt();
    }, 25);
    // Dove il volume non si può cambiare ci si ferma comunque.
    window.setTimeout(() => !this.wanted && this.halt(), 300);
  }

  release(): void {
    this.wanted = false;
    this.halt();
    this.forget();
    document.removeEventListener('visibilitychange', this.refresh);
  }

  private halt() {
    clearInterval(this.fading);
    this.el.pause();
  }

  private next() {
    const src = this.queue.shift();
    if (!src) return;
    this.queue.push(src);
    this.el.src = src;
    this.start();
  }

  private start = () => {
    this.forget();
    if (!this.wanted || document.hidden) return;
    this.el.play().catch((err: unknown) => {
      // Il browser vuole prima un gesto: si riprova al primo tocco o tasto.
      if (this.wanted && err instanceof DOMException && err.name === 'NotAllowedError') {
        GESTURES.forEach((g) => window.addEventListener(g, this.start));
      }
    });
  };

  private forget() {
    GESTURES.forEach((g) => window.removeEventListener(g, this.start));
  }

  /** Con la pagina nascosta (telefono in tasca) la musica tace. */
  private refresh = () => {
    if (document.hidden) this.el.pause();
    else this.start();
  };
}

export interface MusicSwitch {
  off: boolean;
  toggle: () => void;
}

/** Suona la musica chiesta; null = silenzio. La scelta di spegnerla resta memorizzata. */
export function useMusic(music: Music | null): MusicSwitch {
  const [off, setOff] = useState(() => readJSON(OFF_KEY, isBoolean) ?? false);
  const player = useRef<MusicPlayer | null>(null);
  const now = off ? null : music;

  useEffect(() => {
    if (now) (player.current ??= new MusicPlayer()).play(now);
    else player.current?.play(null);
  }, [now]);

  useEffect(
    () => () => {
      player.current?.release();
      player.current = null;
    },
    [],
  );

  return {
    off,
    toggle: () => {
      setOff(!off);
      writeJSON(OFF_KEY, !off);
    },
  };
}
