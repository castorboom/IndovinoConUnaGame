import { expect, test, type Page } from '@playwright/test';
import { join, mockCatalog } from './helpers';

test('party: host su TV, due giocatori, partita completa', async ({ browser }) => {
  const problems: string[] = [];
  const open = async (viewport: { width: number; height: number }): Promise<Page> => {
    const context = await browser.newContext({ viewport, serviceWorkers: 'block' });
    await mockCatalog(context, problems);
    // Registra le vibrazioni chieste dal gioco.
    await context.addInitScript(() => {
      const asked: unknown[] = [];
      Object.assign(window, { asked });
      Object.defineProperty(navigator, 'vibrate', { value: (p: unknown) => asked.push(p) > 0 });
    });
    return context.newPage();
  };
  const host = await open({ width: 1920, height: 1080 });
  const anna = await open({ width: 390, height: 844 }); // telefono
  const bea = await open({ width: 1024, height: 768 }); // iPad

  host.on('dialog', (dialog) => void dialog.accept());
  await host.goto('/party/host');
  await host.getByRole('button', { name: /^Online/ }).click();
  // «Altro» accetta un numero libero e lo riporta nei limiti.
  await host.getByRole('button', { name: 'Altro' }).click();
  const free = host.getByRole('spinbutton', { name: 'Quante canzoni' });
  await free.fill('99');
  await free.press('Enter');
  await expect(free).toHaveValue('50');
  await host.getByRole('button', { name: '5 canzoni', exact: true }).click();
  await expect(free).toBeHidden();
  await host.getByRole('button', { name: 'Crea la stanza' }).click();
  const code = (await host.getByTestId('room-code').innerText()).trim();
  expect(code).toMatch(/^[A-Z2-9]{4}$/);

  // Anna entra dal link del QR, Bea digita il codice a mano.
  await anna.goto(`/party/play/${code}`);
  await join(anna, 'Anna');
  await bea.goto('/party/play');
  await bea.getByLabel('Codice stanza').fill(code.toLowerCase());
  await join(bea, 'Bea');
  await expect(host.getByText('Anna')).toBeVisible();
  await expect(host.getByText('Bea')).toBeVisible();
  await host.screenshot({ path: 'test-results/party-lobby.png' });

  // Un codice inesistente viene rifiutato con un messaggio chiaro.
  const stray = await open({ width: 390, height: 844 });
  await stray.goto('/party/play/ZZZZ');
  await stray.getByLabel('Il tuo nome').fill('Zoe');
  await stray.getByRole('button', { name: 'Entra' }).click();
  await expect(stray.getByText('Stanza non trovata')).toBeVisible();

  const start = host.getByRole('button', { name: 'Inizia la partita' });
  await expect(start).toBeEnabled({ timeout: 20_000 });
  await start.click();

  const correctOf = (round: number) =>
    host.evaluate((i) => JSON.parse(localStorage.getItem('icu:host:v1') ?? '{}').rounds[i].correct as number, round);
  const option = (page: Page, index: number) => page.locator('main button').nth(index);

  // Round 1: Anna indovina, Bea sbaglia; quando hanno risposto tutti si rivela da solo.
  await expect(host.getByRole('heading', { name: 'Round 1 / 5' })).toBeVisible();
  await expect.poll(() => host.evaluate(() => performance.getEntriesByType('resource').some((e) => e.name.includes('/preview/')))).toBe(true);
  await expect(anna.getByText('Round 1 / 5')).toBeVisible();
  await host.screenshot({ path: 'test-results/party-question.png' });
  await anna.screenshot({ path: 'test-results/party-player-question.png' });
  await bea.screenshot({ path: 'test-results/party-ipad-question.png' });
  const buzzes = () => anna.evaluate(() => (window as unknown as { asked: unknown[] }).asked);
  await expect.poll(buzzes).toEqual([[70, 60, 70]]);
  const first = await correctOf(0);
  await option(anna, first).click();
  await expect(anna.getByText('Risposta inviata!')).toBeVisible();
  expect(await buzzes()).toEqual([[70, 60, 70], 35]);
  await option(bea, (first + 1) % 4).click();
  await expect(anna.getByText('Esatto!')).toBeVisible();
  await expect(bea.getByText('Sbagliato')).toBeVisible();
  await expect(host.getByRole('heading', { name: 'Classifica' })).toBeVisible();
  const board = host.getByRole('list', { name: 'Classifica' }).getByRole('listitem');
  await expect(board.first()).toContainText('Anna');
  await host.screenshot({ path: 'test-results/party-reveal.png' });
  await anna.screenshot({ path: 'test-results/party-player-reveal.png' });

  // Un giocatore che ricarica la pagina rientra da solo nella partita.
  await anna.reload();
  await expect(anna.getByText('Esatto!')).toBeVisible();

  // Round 2: risponde solo Anna, l'host rivela in anticipo.
  await host.getByRole('button', { name: 'Prossima canzone' }).click();
  await expect(bea.getByText('Round 2 / 5')).toBeVisible();
  await option(anna, await correctOf(1)).click();
  await host.getByRole('button', { name: 'Rivela subito' }).click();
  await expect(bea.getByText('Tempo scaduto')).toBeVisible();
  await expect(anna.getByText('Serie di 2')).toBeVisible();

  // Anche l'host può ricaricare senza perdere la partita.
  await host.reload();
  await expect(host.getByRole('heading', { name: 'Classifica' })).toBeVisible();

  // Con l'autoplay la canzone successiva parte da sola; fermandolo si torna al pulsante.
  await host.getByRole('button', { name: 'Attiva autoplay' }).click();
  await expect(anna.getByText('Round 3 / 5')).toBeVisible({ timeout: 10_000 });
  await host.getByRole('button', { name: 'Rivela subito' }).click();
  await host.getByRole('button', { name: 'Ferma autoplay' }).click();

  for (let round = 3; round < 5; round++) {
    await host.getByRole('button', { name: 'Prossima canzone' }).click();
    await expect(anna.getByText(`Round ${round + 1} / 5`)).toBeVisible();
    await host.getByRole('button', { name: 'Rivela subito' }).click();
  }
  await host.getByRole('button', { name: 'Classifica finale' }).click();
  await expect(host.getByText(/Vince .*Anna!/)).toBeVisible();
  await expect(anna.getByText('1° posto')).toBeVisible();
  await expect(bea.getByText('2° posto')).toBeVisible();
  await host.screenshot({ path: 'test-results/party-final.png' });

  // Nuova partita nella stessa stanza; poi l'host rimuove Bea e chiude.
  await host.getByRole('button', { name: 'Gioca ancora' }).click();
  await expect(anna.getByText('Sei dentro!')).toBeVisible();
  await host.getByRole('button', { name: 'Rimuovi Bea' }).click();
  await expect(bea.getByText('Non sei più in questa stanza')).toBeVisible();
  await host.getByRole('button', { name: 'Chiudi la partita' }).click();
  await expect(anna.getByText('La stanza è stata chiusa')).toBeVisible();

  expect(problems).toEqual([]);
});
