/** Vibrazioni brevi. Solo dove il browser le offre (Android): Safari su iPhone non le permette ai siti. */
export const TAP = 35;
/** Due colpi: è uscita la domanda e il tempo corre. */
export const START = [70, 60, 70];

export function buzz(pattern: number | number[]): void {
  try {
    navigator.vibrate?.(pattern);
  } catch {
    // È solo un di più: il gioco va avanti anche senza.
  }
}
