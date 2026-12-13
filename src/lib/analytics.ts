/**
 * Banner cookie (CookieYes) e Google Tag Manager, caricati solo in produzione.
 * Niente script inline: così la Content-Security-Policy può vietarli.
 */
function load(src: string, id?: string): void {
  const el = document.createElement('script');
  el.src = src;
  el.async = true;
  if (id) el.id = id;
  document.head.append(el);
}

export function initAnalytics(): void {
  if (!import.meta.env.PROD || import.meta.env.VITE_FIREBASE_EMULATOR) return;
  const cookieYes: string | undefined = import.meta.env.VITE_COOKIEYES_ID;
  const gtm: string | undefined = import.meta.env.VITE_GTM_ID;
  if (cookieYes && /^[a-f0-9]+$/.test(cookieYes)) {
    load(`https://cdn-cookieyes.com/client_data/${cookieYes}/script.js`, 'cookieyes');
  }
  if (gtm && /^GTM-[A-Z0-9]+$/.test(gtm)) {
    const w = window as unknown as { dataLayer?: unknown[] };
    w.dataLayer = w.dataLayer ?? [];
    w.dataLayer.push({ 'gtm.start': Date.now(), event: 'gtm.js' });
    load(`https://www.googletagmanager.com/gtm.js?id=${gtm}`);
  }
}
