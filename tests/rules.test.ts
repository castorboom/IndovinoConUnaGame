import { readFileSync } from 'node:fs';
import { assertFails, assertSucceeds, initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import { get, ref, serverTimestamp, set, update, remove } from 'firebase/database';
import { afterAll, beforeAll, beforeEach, describe, it } from 'vitest';

/** Test delle regole di sicurezza: richiede l'emulatore (npm run test:rules). */
let env: RulesTestEnvironment;
const CODE = 'ABCD';

const dbOf = (uid: string | null) => (uid ? env.authenticatedContext(uid) : env.unauthenticatedContext()).database();
const room = (uid: string | null, path = '', code = CODE) => ref(dbOf(uid), `rooms/${code}${path ? `/${path}` : ''}`);
const newRoom = (host: string) => ({ meta: { host, createdAt: serverTimestamp() }, state: { phase: 'lobby', round: 0, total: 5 } });
const question = { phase: 'question', round: 0, roundId: 'r0', total: 5, options: ['a', 'b', 'c', 'd'], startedAt: serverTimestamp(), durationMs: 30000 };
const player = (name = 'Anna') => ({ name, avatar: '🎤', joinedAt: serverTimestamp() });

beforeAll(async () => {
  env = await initializeTestEnvironment({
    projectId: 'demo-indovino',
    database: { host: '127.0.0.1', port: 9000, rules: readFileSync('database.rules.json', 'utf8') },
  });
});
afterAll(() => env.cleanup());
beforeEach(() => env.clearDatabase());

async function playingRoom() {
  await set(room('host'), newRoom('host'));
  await set(room('p1', 'players/p1'), player());
  await set(room('host', 'state'), question);
}

describe('stanze', () => {
  it('serve essere autenticati', async () => {
    await assertFails(set(room(null), newRoom('host')));
    await set(room('host'), newRoom('host'));
    await assertFails(get(room(null, 'state')));
    await assertFails(get(ref(dbOf('host'), 'rooms')));
  });
  it('si crea una stanza solo a proprio nome e con codice valido', async () => {
    await assertFails(set(room('mallory'), newRoom('host')));
    await assertFails(set(room('host', '', 'abcd'), newRoom('host')));
    await assertFails(set(room('host', '', 'ABCDE'), newRoom('host')));
    await assertSucceeds(set(room('host'), newRoom('host')));
  });
  it('nessuno può rubare, modificare o cancellare la stanza di un altro', async () => {
    await set(room('host'), newRoom('host'));
    await assertFails(set(room('mallory'), newRoom('mallory')));
    await assertFails(set(room('mallory', 'meta/host'), 'mallory'));
    await assertFails(set(room('mallory', 'state'), question));
    await assertFails(set(room('mallory', 'scores/mallory'), { score: 9999, delta: 0, correct: true, streak: 1 }));
    await assertFails(remove(room('mallory')));
    await assertSucceeds(remove(room('host')));
  });
  it('una stanza abbandonata da più di 12 ore può essere riutilizzata', async () => {
    await env.withSecurityRulesDisabled((ctx) =>
      set(ref(ctx.database(), `rooms/${CODE}`), { meta: { host: 'old', createdAt: Date.now() - 13 * 3600_000 }, state: { phase: 'lobby', round: 0, total: 5 } }),
    );
    await assertSucceeds(set(room('host'), newRoom('host')));
  });
  it("lo stato accetta solo campi previsti e copertine dell'host fidato", async () => {
    await set(room('host'), newRoom('host'));
    await assertFails(set(room('host', 'state'), { ...question, phase: 'hacked' }));
    await assertFails(set(room('host', 'state'), { ...question, extra: 1 }));
    const reveal = { correct: 1, title: 't', artist: 'a' };
    await assertFails(set(room('host', 'state'), { phase: 'reveal', round: 0, total: 5, reveal: { ...reveal, artwork: 'https://evil.example/x.jpg' } }));
    await assertSucceeds(set(room('host', 'state'), { phase: 'reveal', round: 0, total: 5, reveal: { ...reveal, artwork: 'https://is1-ssl.mzstatic.com/x.jpg' } }));
  });
});

describe('schermo', () => {
  it("lo scrive solo l'host, lo legge chi è autenticato", async () => {
    await set(room('host'), newRoom('host'));
    await assertSucceeds(set(room('host', 'screen'), '{"mode":"offline"}'));
    await assertFails(set(room('mallory', 'screen'), '{}'));
    await assertFails(set(room('host', 'screen'), 'x'.repeat(12001)));
    await assertFails(set(room('host', 'screen'), { not: 'a string' }));
    await assertSucceeds(get(room('p1', 'screen')));
    await assertFails(get(room(null, 'screen')));
  });
});

describe('giocatori', () => {
  beforeEach(() => set(room('host'), newRoom('host')));

  it('ci si iscrive solo come se stessi, in stanze esistenti e con dati validi', async () => {
    await assertSucceeds(set(room('p1', 'players/p1'), player()));
    await assertFails(set(room('p1', 'players/p2'), player()));
    await assertFails(set(room('p1', 'players/p1', 'ZZZZ'), player()));
    await assertFails(set(room('p1', 'players/p1'), player('x'.repeat(17))));
    await assertFails(set(room('p1', 'players/p1'), { ...player(), admin: true }));
    await assertFails(set(room('p1', 'players/p1'), { name: 'Anna', avatar: '🎤' }));
  });
  it("l'host può rimuovere un giocatore, gli altri no", async () => {
    await set(room('p1', 'players/p1'), player());
    await assertFails(remove(room('p2', 'players/p1')));
    await assertSucceeds(update(room('host'), { 'players/p1': null, 'scores/p1': null }));
  });
});

describe('risposte', () => {
  beforeEach(playingRoom);
  const answer = (choice = 1) => ({ choice, at: serverTimestamp() });

  it('una sola risposta per round, con orario del server', async () => {
    await assertFails(set(room('p1', 'answers/r0/p1'), { choice: 1, at: Date.now() - 20000 }));
    await assertFails(set(room('p1', 'answers/r0/p1'), answer(4)));
    await assertFails(set(room('p1', 'answers/r0/p1'), answer(1.5)));
    await assertSucceeds(set(room('p1', 'answers/r0/p1'), answer()));
    await assertFails(set(room('p1', 'answers/r0/p1'), answer(2)));
    await assertFails(remove(room('p1', 'answers/r0/p1')));
  });
  it('non si risponde per altri, da non iscritti o fuori dal round in corso', async () => {
    await assertFails(set(room('p2', 'answers/r0/p1'), answer()));
    await assertFails(set(room('p2', 'answers/r0/p2'), answer()));
    await assertFails(set(room('p1', 'answers/r1/p1'), answer()));
    await set(room('host', 'state'), { phase: 'reveal', round: 0, roundId: 'r0', total: 5, reveal: { correct: 1, title: 't', artist: 'a' } });
    await assertFails(set(room('p1', 'answers/r0/p1'), answer()));
  });
  it("le risposte degli altri le legge solo l'host", async () => {
    await set(room('p1', 'answers/r0/p1'), answer());
    await set(room('p2', 'players/p2'), player('Bea'));
    await assertFails(get(room('p2', 'answers/r0/p1')));
    await assertFails(get(room('p2', 'answers/r0')));
    await assertFails(get(room('p2', 'answers')));
    await assertSucceeds(get(room('p1', 'answers/r0/p1')));
    await assertSucceeds(get(room('host', 'answers/r0')));
  });
});
