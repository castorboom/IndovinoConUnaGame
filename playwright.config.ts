import { defineConfig } from '@playwright/test';

/**
 * Test end-to-end sulla build di produzione (CSP inclusa), con gli emulatori
 * Firebase e il catalogo musicale simulato. Avvio: npm run test:e2e
 */
export default defineConfig({
  testDir: 'tests/e2e',
  timeout: 60_000,
  workers: 1,
  reporter: 'list',
  use: {
    baseURL: 'http://127.0.0.1:4173',
    serviceWorkers: 'block',
    launchOptions: { args: ['--autoplay-policy=no-user-gesture-required'] },
  },
  webServer: {
    command: 'npm run build && npx vite preview --host 127.0.0.1 --port 4173 --strictPort',
    url: 'http://127.0.0.1:4173',
    reuseExistingServer: false,
    timeout: 120_000,
    env: {
      VITE_FIREBASE_EMULATOR: '1',
      VITE_FIREBASE_PROJECT_ID: 'demo-indovino',
      VITE_FIREBASE_DATABASE_URL: 'https://demo-indovino-default-rtdb.firebaseio.com',
    },
  },
});
