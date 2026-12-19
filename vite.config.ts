import { copyFileSync } from 'node:fs';
import { resolve } from 'node:path';
import tailwindcss from '@tailwindcss/vite';
import react from '@vitejs/plugin-react';
import { defineConfig, loadEnv, type Plugin } from 'vite';
import { VitePWA } from 'vite-plugin-pwa';

/**
 * Content-Security-Policy applicata come <meta> nella build: funziona sia su
 * Firebase Hosting sia su GitHub Pages (che non permette header custom).
 */
function csp(emulator: boolean, authDomain: string | undefined): Plugin {
  const firebase = [
    'https://*.firebaseio.com',
    'wss://*.firebaseio.com',
    'https://*.firebasedatabase.app',
    'wss://*.firebasedatabase.app',
    'https://identitytoolkit.googleapis.com',
    'https://securetoken.googleapis.com',
    // Catalogo pubblicato e backoffice.
    'https://firestore.googleapis.com',
  ];
  // Login Google del backoffice: lo script di Google e l'iframe del dominio di autenticazione.
  const authFrame = authDomain ? `https://${authDomain}` : '';
  const local = emulator ? ['http://127.0.0.1:9000', 'ws://127.0.0.1:9000', 'http://127.0.0.1:9099'] : [];
  const analytics = [
    'https://*.google-analytics.com',
    'https://*.analytics.google.com',
    'https://*.googletagmanager.com',
    'https://*.cookieyes.com',
    'https://cdn-cookieyes.com',
  ];
  const policy = [
    "default-src 'self'",
    `script-src 'self' https://www.googletagmanager.com https://cdn-cookieyes.com https://apis.google.com`,
    "style-src 'self' 'unsafe-inline'",
    "img-src 'self' data: https://*.mzstatic.com https://*.google-analytics.com https://*.googletagmanager.com https://cdn-cookieyes.com",
    "media-src 'self' https://*.itunes.apple.com https://*.mzstatic.com",
    `connect-src 'self' https://itunes.apple.com ${[...firebase, ...local, ...analytics].join(' ')}`,
    "font-src 'self'",
    "worker-src 'self'",
    "manifest-src 'self'",
    authFrame ? `frame-src ${authFrame}` : "frame-src 'none'",
    "object-src 'none'",
    "base-uri 'self'",
    "form-action 'self'",
  ].join('; ');
  return {
    name: 'csp-meta',
    apply: 'build',
    transformIndexHtml: () => [
      { tag: 'meta', attrs: { 'http-equiv': 'Content-Security-Policy', content: policy }, injectTo: 'head-prepend' },
    ],
  };
}

/** GitHub Pages serve 404.html per i percorsi sconosciuti: lo usiamo come fallback SPA. */
function spaFallback(): Plugin {
  return {
    name: 'spa-404',
    apply: 'build',
    closeBundle() {
      const dist = resolve(import.meta.dirname, 'dist');
      copyFileSync(resolve(dist, 'index.html'), resolve(dist, '404.html'));
    },
  };
}

export default defineConfig(({ mode }) => {
  const env = loadEnv(mode, process.cwd(), 'VITE_');
  const emulator = Boolean(process.env.VITE_FIREBASE_EMULATOR ?? env.VITE_FIREBASE_EMULATOR);
  return {
    build: { sourcemap: false, target: 'es2022' },
    plugins: [
      react(),
      tailwindcss(),
      csp(emulator, env.VITE_FIREBASE_AUTH_DOMAIN),
      VitePWA({
        registerType: 'autoUpdate',
        injectRegister: false,
        includeAssets: ['favicon.ico', 'apple-touch-icon.png', '*.svg'],
        manifest: {
          id: '/',
          name: "L'Indovino con Una!",
          short_name: 'Indovino',
          description: 'Il gioco musicale delle hit italiane. Da soli o in modalità Party su TV e iPad.',
          lang: 'it',
          start_url: '/',
          scope: '/',
          display: 'standalone',
          orientation: 'any',
          background_color: '#121212',
          theme_color: '#121212',
          categories: ['games', 'music', 'entertainment'],
          icons: [
            { src: '/android-chrome-192x192.png', sizes: '192x192', type: 'image/png' },
            { src: '/android-chrome-512x512.png', sizes: '512x512', type: 'image/png' },
          ],
          shortcuts: [
            { name: 'Ospita un Party', url: '/party/host' },
            { name: 'Partecipa a un Party', url: '/party/play' },
            { name: 'Schermo per la TV', url: '/party/screen' },
          ],
        },
        workbox: {
          navigateFallback: '/index.html',
          // /admin va sempre in rete: serve il suo header COOP per il login Google.
          navigateFallbackDenylist: [/^\/admin/],
          globPatterns: ['**/*.{js,css,html,svg,png,ico,webmanifest}'],
          // Il backoffice non va precaricato sui dispositivi dei giocatori.
          globIgnores: ['**/Admin-*.js'],
          cleanupOutdatedCaches: true,
          // Senza questi la versione nuova resta «in attesa» finché non si chiudono tutte le schede:
          // sulle TV, dove il browser resta aperto, ricaricare la pagina mostrava sempre la vecchia.
          skipWaiting: true,
          clientsClaim: true,
          runtimeCaching: [
            {
              urlPattern: /^https:\/\/[a-z0-9-]+\.mzstatic\.com\/.*/i,
              handler: 'CacheFirst',
              options: {
                cacheName: 'artwork',
                expiration: { maxEntries: 120, maxAgeSeconds: 60 * 60 * 24 * 30 },
                cacheableResponse: { statuses: [0, 200] },
              },
            },
          ],
        },
      }),
      spaFallback(),
    ],
    test: {
      include: ['src/**/*.test.ts'],
      environment: 'node',
    },
  };
});
