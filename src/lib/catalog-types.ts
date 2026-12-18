import { isRecord } from './text';

export interface Track {
  id: number;
  title: string;
  artist: string;
  previewUrl: string;
  artwork: string;
  url: string;
  /** Durata del brano intero (solo dai risultati iTunes, per gli abbinamenti). */
  durationMs?: number;
  /** Genere e anno secondo iTunes (solo dai risultati di ricerca, per il backoffice). */
  genre?: string;
  releaseYear?: number;
  /** Anno di uscita, quando il catalogo pubblicato lo conosce. */
  year?: number;
}

export function isTrack(value: unknown): value is Track {
  return (
    isRecord(value) &&
    typeof value.id === 'number' &&
    typeof value.title === 'string' &&
    typeof value.artist === 'string' &&
    typeof value.previewUrl === 'string' &&
    typeof value.artwork === 'string' &&
    typeof value.url === 'string'
  );
}
