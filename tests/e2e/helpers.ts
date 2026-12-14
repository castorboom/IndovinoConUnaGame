import { expect, type BrowserContext, type Page } from '@playwright/test';

/** WAV silenzioso: sostituisce le anteprime audio reali. */
function silentWav(seconds: number): Buffer {
  const rate = 8000;
  const data = Buffer.alloc(rate * seconds, 128);
  const header = Buffer.alloc(44);
  header.write('RIFF', 0);
  header.writeUInt32LE(36 + data.length, 4);
  header.write('WAVEfmt ', 8);
  header.writeUInt32LE(16, 16);
  header.writeUInt16LE(1, 20);
  header.writeUInt16LE(1, 22);
  header.writeUInt32LE(rate, 24);
  header.writeUInt32LE(rate, 28);
  header.writeUInt16LE(1, 32);
  header.writeUInt16LE(8, 34);
  header.write('data', 36);
  header.writeUInt32LE(data.length, 40);
  return Buffer.concat([header, data]);
}

const PIXEL = Buffer.from('iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNkYPhfDwAChwGA60e6kgAAAABJRU5ErkJggg==', 'base64');
const WAV = silentWav(30);

function tracks(artist: string) {
  return Array.from({ length: 3 }, (_, i) => {
    const id = [...artist].reduce((h, c) => (h * 31 + c.charCodeAt(0)) % 1_000_000, 7) * 10 + i;
    return {
      kind: 'song',
      trackId: id,
      trackName: `Successo ${i + 1} di ${artist}`,
      artistName: artist,
      previewUrl: `https://audio-ssl.itunes.apple.com/preview/${id}.wav`,
      artworkUrl100: `https://is1-ssl.mzstatic.com/image/${id}/100x100bb.jpg`,
      trackViewUrl: `https://music.apple.com/it/song/${id}`,
    };
  });
}

/**
 * Simula iTunes Search API, anteprime e copertine; segnala le violazioni CSP.
 * Firestore risponde «nessun catalogo pubblicato»: il gioco usa iTunes.
 */
export async function mockCatalog(context: BrowserContext, problems: string[]): Promise<void> {
  let lastArtist = 'elisa';
  await context.route('https://itunes.apple.com/search**', (route) => {
    const params = new URL(route.request().url()).searchParams;
    if (params.get('attribute') === 'artistTerm') lastArtist = params.get('term') ?? lastArtist;
    return route.fulfill({ json: { results: tracks(lastArtist) } });
  });
  await context.route('https://audio-ssl.itunes.apple.com/**', (route) => route.fulfill({ body: WAV, contentType: 'audio/wav' }));
  await context.route('https://*.mzstatic.com/**', (route) => route.fulfill({ body: PIXEL, contentType: 'image/png' }));
  await context.route('https://firestore.googleapis.com/**', (route) => route.fulfill({ json: {} }));
  context.on('console', (msg) => {
    if (msg.type() === 'error') problems.push(msg.text());
  });
  context.on('weberror', (err) => problems.push(String(err.error())));
}

export async function join(page: Page, name: string): Promise<void> {
  await page.getByLabel('Il tuo nome').fill(name);
  await page.getByRole('button', { name: 'Entra' }).click();
  await expect(page.getByText('Sei dentro!')).toBeVisible();
}
