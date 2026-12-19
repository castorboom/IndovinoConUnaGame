import { expect, test, type BrowserContext, type Page } from '@playwright/test';
import { join, mockCatalog } from './helpers';

const played = (page: Page) => page.evaluate(() => performance.getEntriesByType('resource').some((e) => e.name.includes('/preview/')));

test('online: l’host gioca anche lui e lo Schermo si proietta (seconda finestra e codice)', async ({ browser }) => {
  const problems: string[] = [];
  const context = async (viewport = { width: 1280, height: 720 }): Promise<BrowserContext> => {
    const ctx = await browser.newContext({ viewport, serviceWorkers: 'block' });
    await mockCatalog(ctx, problems);
    return ctx;
  };
  const hostCtx = await context();
  const host = await hostCtx.newPage();
  await host.goto('/party/host');
  await host.getByRole('button', { name: /^Online/ }).click();
  await host.getByRole('button', { name: '5 canzoni', exact: true }).click();
  await host.getByLabel('Il tuo nome, se giochi anche tu').fill('Leo');
  await host.getByRole('button', { name: 'Crea la stanza' }).click();
  const code = (await host.getByTestId('room-code').innerText()).trim();

  // Schermo nella stessa sessione del browser (seconda finestra / scheda da trasmettere)…
  const windowScreen = await hostCtx.newPage();
  await windowScreen.goto('/party/screen');
  await expect(windowScreen.getByTestId('room-code')).toHaveText(code);
  // …e Schermo su un altro dispositivo, collegato con il codice.
  const tv = await (await context({ width: 1920, height: 1080 })).newPage();
  await tv.goto('/party/screen');
  await tv.getByLabel('Codice della stanza').fill(code);
  await tv.getByRole('button', { name: 'Collega' }).click();
  await expect(tv.getByTestId('room-code')).toHaveText(code);

  const anna = await (await context({ width: 390, height: 844 })).newPage();
  await anna.goto(`/party/play/${code}`);
  await join(anna, 'Anna');
  await expect(tv.getByText('Anna')).toBeVisible();
  await expect(tv.getByText('Leo')).toBeVisible();
  // Lo Schermo è solo per il pubblico: nessun comando della Regia.
  await expect(tv.getByRole('button', { name: 'Inizia la partita' })).toHaveCount(0);
  await expect(tv.getByRole('button', { name: /Rimuovi/ })).toHaveCount(0);

  // L'audio viene spostato sullo Schermo proiettato.
  await host.getByRole('button', { name: 'Proietta sulla TV' }).click();
  await host.getByRole('checkbox').check();
  await host.getByRole('button', { name: 'Chiudi', exact: true }).click();
  // Una Regia muta deve dire perché, e permettere di tornare indietro.
  await expect(host.getByText("L'audio esce dallo Schermo")).toBeVisible();
  await expect(host.getByRole('button', { name: 'Fallo uscire da qui' })).toBeVisible();

  const start = host.getByRole('button', { name: 'Inizia la partita' });
  await expect(start).toBeEnabled({ timeout: 20_000 });
  await start.click();
  await expect(tv.getByRole('heading', { name: 'Round 1 / 5' })).toBeVisible();
  await expect(windowScreen.getByRole('heading', { name: 'Round 1 / 5' })).toBeVisible();
  await expect.poll(() => played(windowScreen)).toBe(true);
  await expect.poll(() => played(tv)).toBe(true);
  expect(await played(host)).toBe(false);
  await tv.screenshot({ path: 'test-results/screen-online-question.png' });

  // L'host risponde a risposta multipla come gli altri.
  const correct = await host.evaluate(() => JSON.parse(localStorage.getItem('icu:host:v1') ?? '{}').rounds[0].correct as number);
  await host.locator('ul li button').nth(correct).click();
  await expect(host.getByText('La tua', { exact: true })).toBeVisible();
  await anna.locator('main button').nth((correct + 1) % 4).click();
  await expect(tv.getByRole('heading', { name: 'Classifica' })).toBeVisible();
  await expect(tv.getByRole('list', { name: 'Classifica' }).getByRole('listitem').first()).toContainText('Leo');
  await expect(windowScreen.getByRole('list', { name: 'Classifica' }).getByRole('listitem').first()).toContainText('Leo');
  await expect(anna.getByText('Sbagliato')).toBeVisible();

  expect(problems).toEqual([]);
});

test('in presenza: il presentatore fa ascoltare, vede la risposta e assegna i punti', async ({ browser }) => {
  const problems: string[] = [];
  const hostCtx = await browser.newContext({ viewport: { width: 430, height: 932 }, serviceWorkers: 'block' });
  await mockCatalog(hostCtx, problems);
  const host = await hostCtx.newPage();
  host.on('dialog', (dialog) => void dialog.accept());
  await host.goto('/party/host');
  await host.getByRole('button', { name: /^In presenza/ }).click();
  await host.getByRole('button', { name: '5 canzoni', exact: true }).click();
  for (const name of ['Rossi', 'Verdi']) {
    await host.getByLabel('Nome del giocatore o della squadra').fill(name);
    await host.getByRole('button', { name: 'Aggiungi' }).click();
  }
  await host.getByRole('button', { name: 'Avanti' }).click();

  const screen = await hostCtx.newPage();
  await screen.setViewportSize({ width: 1920, height: 1080 });
  await screen.goto('/party/screen');
  await expect(screen.getByText('Pronti a indovinare?')).toBeVisible();
  await expect(screen.getByText('Rossi')).toBeVisible();

  const start = host.getByRole('button', { name: 'Inizia la partita' });
  await expect(start).toBeEnabled({ timeout: 20_000 });
  await start.click();
  await expect(screen.getByText('Ascolto 1 di 6 · 1 secondo')).toBeVisible();
  await expect(screen.getByText('Vale 6 punti')).toBeVisible();

  // Il primo ascolto dura un secondo e si ferma da solo.
  await host.getByRole('button', { name: 'Fai ascoltare 1 s' }).click();
  await expect(host.getByRole('button', { name: 'Ferma', exact: true })).toBeVisible();
  await expect(screen.getByText('In ascolto…')).toBeVisible();
  await expect(host.getByRole('button', { name: 'Fai ascoltare 1 s' })).toBeVisible({ timeout: 5000 });
  expect(await played(host)).toBe(true);

  await host.getByRole('button', { name: 'Allunga a 2 s' }).click();
  await expect(screen.getByText('Ascolto 2 di 6 · 2 secondi')).toBeVisible();
  await expect(screen.getByText('Vale 5 punti')).toBeVisible();

  // Solo la Regia vede la risposta esatta, e solo su richiesta.
  const title = await host.evaluate(() => JSON.parse(localStorage.getItem('icu:presenter:v1') ?? '{}').rounds[0].track.title as string);
  await expect(host.getByText(title)).toHaveCount(0);
  await host.getByRole('button', { name: /Mostra la risposta/ }).click();
  await expect(host.getByTestId('answer')).toContainText(title);
  await expect(screen.getByText(title)).toHaveCount(0);
  await host.screenshot({ path: 'test-results/presenter-question.png' });
  await screen.screenshot({ path: 'test-results/screen-offline-question.png' });

  await host.getByRole('button', { name: /Rossi/ }).first().click();
  await expect(screen.getByText('Indovinata da Rossi!')).toBeVisible();
  await expect(screen.getByText(title)).toBeVisible();
  await expect(host.getByTestId('score-Rossi')).toHaveText('5');
  await host.getByRole('button', { name: 'Aggiungi un punto a Verdi' }).click();
  await expect(host.getByTestId('score-Verdi')).toHaveText('1');
  await screen.screenshot({ path: 'test-results/screen-offline-reveal.png' });

  // Schermo su un altro dispositivo: il codice nasce solo quando serve.
  await host.getByRole('button', { name: 'Proietta sulla TV' }).click();
  await host.getByRole('button', { name: 'Genera un codice per lo Schermo' }).click();
  const code = (await host.getByTestId('screen-code').innerText()).trim();
  await host.getByRole('button', { name: 'Chiudi', exact: true }).click();
  const tvCtx = await browser.newContext({ viewport: { width: 1280, height: 720 }, serviceWorkers: 'block' });
  await mockCatalog(tvCtx, problems);
  const tv = await tvCtx.newPage();
  await tv.goto(`/party/screen/${code}`);
  await expect(tv.getByText('Indovinata da Rossi!')).toBeVisible();

  // La partita sopravvive a un ricaricamento della Regia.
  await host.reload();
  await expect(host.getByTestId('score-Rossi')).toHaveText('5');

  for (let round = 1; round < 5; round++) {
    await host.getByRole('button', { name: 'Prossima canzone' }).click();
    await expect(tv.getByRole('heading', { name: `Round ${round + 1} / 5` })).toBeVisible();
    await host.getByRole('button', { name: 'Nessuno: rivela la canzone' }).click();
    await expect(screen.getByText(/Nessuno l.ha indovinata/)).toBeVisible();
  }
  await host.getByRole('button', { name: 'Classifica finale' }).click();
  await expect(screen.getByText(/Vince .*Rossi!/)).toBeVisible();
  await expect(tv.getByText(/Vince .*Rossi!/)).toBeVisible();

  expect(problems).toEqual([]);
});
