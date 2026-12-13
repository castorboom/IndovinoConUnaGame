import { initializeApp } from 'firebase/app';
import { browserLocalPersistence, connectAuthEmulator, indexedDBLocalPersistence, initializeAuth } from 'firebase/auth';
import { connectDatabaseEmulator, forceWebSockets, getDatabase } from 'firebase/database';

const env = import.meta.env;

const config = {
  apiKey: env.VITE_FIREBASE_API_KEY as string | undefined,
  authDomain: env.VITE_FIREBASE_AUTH_DOMAIN as string | undefined,
  databaseURL: env.VITE_FIREBASE_DATABASE_URL as string | undefined,
  projectId: env.VITE_FIREBASE_PROJECT_ID as string | undefined,
  appId: env.VITE_FIREBASE_APP_ID as string | undefined,
};

export const firebaseConfigured = Boolean(config.apiKey && config.databaseURL && config.projectId);

// Solo WebSocket: il long-polling richiederebbe di allentare la CSP.
forceWebSockets();

// Senza configurazione resta disponibile la sola modalità «in presenza».
const app = firebaseConfigured ? initializeApp(config) : null;
export const firebaseApp = app;
export const db = app ? getDatabase(app) : null;
/** Accesso anonimo: ogni dispositivo ha un'identità che le regole del database possono verificare. */
export const auth = app ? initializeAuth(app, { persistence: [indexedDBLocalPersistence, browserLocalPersistence] }) : null;

if (db && auth && env.VITE_FIREBASE_EMULATOR) {
  connectDatabaseEmulator(db, '127.0.0.1', 9000);
  connectAuthEmulator(auth, 'http://127.0.0.1:9099', { disableWarnings: true });
}
