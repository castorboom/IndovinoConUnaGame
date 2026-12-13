import { describe, expect, it } from 'vitest';
import { addGuess, currentStep, dayKey, isFinished, isWon, recordResult, score, shareText, type Game } from './game';

const empty: Game = { key: '20261213', guesses: [] };
const skip = { kind: 'skip' } as const;

describe('gioco classico', () => {
  it('formatta il giorno', () => {
    expect(dayKey(new Date(2026, 0, 5))).toBe('20260105');
  });
  it('avanza di un passo a ogni tentativo e finisce dopo sei', () => {
    let game = empty;
    for (let i = 0; i < 6; i++) {
      expect(isFinished(game)).toBe(false);
      expect(currentStep(game)).toBe(i);
      game = addGuess(game, skip);
    }
    expect(isFinished(game)).toBe(true);
    expect(isWon(game)).toBe(false);
    expect(addGuess(game, skip)).toBe(game);
  });
  it('si ferma alla risposta giusta', () => {
    const game = addGuess(addGuess(empty, skip), { kind: 'correct', label: 'x' });
    expect(isWon(game)).toBe(true);
    expect(addGuess(game, skip)).toBe(game);
    expect(score(game)).toBe(88);
  });
  it('aggiorna le statistiche senza mutarle', () => {
    const stats = { wins: [0, 0, 0, 0, 0, 0], fails: 0 };
    const won = addGuess(addGuess(empty, { kind: 'wrong', label: 'y' }), { kind: 'correct', label: 'x' });
    expect(recordResult(stats, won)).toEqual({ wins: [0, 1, 0, 0, 0, 0], fails: 0 });
    expect(recordResult(stats, { ...empty, guesses: Array(6).fill(skip) })).toEqual({ wins: [0, 0, 0, 0, 0, 0], fails: 1 });
    expect(stats.fails).toBe(0);
  });
  it('costruisce il testo da condividere', () => {
    const won = addGuess(addGuess(empty, skip), { kind: 'correct', label: 'x' });
    expect(shareText(won)).toContain('🔉⬛️🟩⬜⬜⬜⬜');
  });
});
