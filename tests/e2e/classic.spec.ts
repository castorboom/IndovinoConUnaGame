import { expect, test } from '@playwright/test';
import { mockCatalog } from './helpers';

test('gioco classico: ascolto, tentativi, vittoria e statistiche', async ({ context, page }) => {
  const problems: string[] = [];
  await mockCatalog(context, problems);
  await page.goto('/');

  await page.getByRole('button', { name: 'Inizia' }).click();
  await expect(page.getByRole('button', { name: 'Conferma' })).toBeDisabled();

  // Al primo tentativo si ascolta un solo secondo, poi la riproduzione si ferma da sola.
  await page.getByRole('button', { name: 'Avvia', exact: true }).click();
  await expect(page.getByRole('button', { name: 'Ferma', exact: true })).toBeVisible();
  await expect(page.getByRole('button', { name: 'Avvia', exact: true })).toBeVisible({ timeout: 4000 });

  await page.getByRole('button', { name: 'Salta' }).click();
  await expect(page.getByText('SALTATO')).toBeVisible();

  // Il catalogo simulato ha 3 brani per artista: provandoli tutti si vince di sicuro.
  for (let i = 0; i < 3; i++) {
    await page.getByRole('combobox').fill('successo');
    await page.getByRole('option').nth(i).click();
    await page.getByRole('button', { name: 'Conferma' }).click();
    if (await page.getByText('Condividi il risultato').isVisible()) break;
  }
  await expect(page.getByText('Condividi il risultato')).toBeVisible();
  await expect(page.getByRole('link', { name: 'Apple Music' })).toHaveAttribute('rel', 'noopener noreferrer');
  await page.screenshot({ path: 'test-results/classic-result.png' });

  await page.getByRole('button', { name: 'Statistiche' }).click();
  await expect(page.getByRole('dialog').getByText('100%')).toBeVisible();
  await page.keyboard.press('Escape');

  // La partita del giorno resta salvata dopo un ricaricamento.
  await page.reload();
  await expect(page.getByText('Condividi il risultato')).toBeVisible();

  await page.getByRole('button', { name: "Un'altra canzone" }).click();
  await expect(page.getByRole('button', { name: 'Conferma' })).toBeVisible();

  expect(problems).toEqual([]);
});
