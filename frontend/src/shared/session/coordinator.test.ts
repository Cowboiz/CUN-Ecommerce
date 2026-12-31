import { QueryClient } from '@tanstack/react-query';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { setCsrfCookie, startBrowser } from '../../../test/browser';
import { type FakeBackend, gate, LostAnswer, PASSWORD, problem } from '../../../test/fakeBackend';
import { getJson, sendJson } from '../api/client';
import { SessionCoordinator } from './coordinator';
import { parseUser } from './currentUser';

const ME = '/api/v1/auth/me';
const LOGIN = '/api/v1/auth/login';
const LOGOUT = '/api/v1/auth/logout';
/** No address of CUN. The model answers with the account of the session, so a test sees whose data it is. */
const DATA = '/api/v1/me/anything';
const PASSWORDS = { currentPassword: PASSWORD, newPassword: 'another horse battery' };

const post = (path: `/api/${string}`, expected: number, body?: unknown) => (csrfToken: string) =>
  sendJson('POST', path, expected, {
    csrfToken,
    body,
    ...(expected === 200 && { parse: (x) => x }),
  });

let backend: FakeBackend;
let jar: { session: string | undefined };
let locks: LockManager;
const tabs: SessionCoordinator[] = [];

/** Two of these behave like two tabs: common cookies, locks and messages, but own memory. */
function openTab(waitMs?: number) {
  const queries = new QueryClient();
  const tab = new SessionCoordinator(queries, waitMs);
  tabs.push(tab);
  return {
    tab,
    queries,
    login: (email: string) =>
      tab.change((send) => send(post(LOGIN, 200, { email, password: PASSWORD }))),
    logout: () => tab.change((send) => send(post(LOGOUT, 204)), { isLogout: true }),
    who: () =>
      tab.present?.status === 'authenticated' ? tab.present.user.displayName : tab.present?.status,
  };
}

const count = (line: string) => backend.log.filter((entry) => entry.startsWith(line)).length;

beforeEach(() => {
  ({ backend, jar } = startBrowser());
  locks = navigator.locks;
});

afterEach(async () => {
  tabs.splice(0).forEach((tab) => {
    tab.close();
  });
  // What a tab has heard just now is still being asked. It would reach the backend of the next test.
  await locks.request('cun-session', {}, () => undefined);
  expect(backend.overlaps, 'requests about the session at the same time').toEqual([]);
});

describe('one tab', () => {
  it('knows a guest, a login and a logout only from the server', async () => {
    const a = openTab();
    expect(a.tab.present).toBeUndefined();

    await a.tab.refresh();
    expect(a.who()).toBe('anonymous');
    await a.login('an@example.test');
    expect(a.who()).toBe('An');
    await a.logout();
    expect(a.who()).toBe('anonymous');

    expect(backend.log).toEqual([
      `GET ${ME} guest`,
      `POST ${LOGIN} guest`,
      `GET ${ME} an`,
      `POST ${LOGOUT} an`,
      `GET ${ME} guest`,
    ]);
  });

  it('gets the token for a guest after a session that was ended elsewhere, with one more request', async () => {
    const a = openTab();
    await a.login('an@example.test');
    backend.endSessionsOf('an@example.test');
    setCsrfCookie(null);
    backend.log.length = 0;

    await a.tab.refresh();

    expect(a.who()).toBe('anonymous');
    expect(count(`GET ${ME}`)).toBe(2);
    await a.login('an@example.test');
    expect(a.who()).toBe('An');
  });

  it('repeats a refused token once with the new one', async () => {
    const a = openTab();
    await a.tab.refresh();
    backend.beforeNext(LOGIN, () => problem(403, 'CSRF_TOKEN_INVALID'));

    await a.login('an@example.test');

    expect(a.who()).toBe('An');
    expect(count(`POST ${LOGIN}`)).toBe(2);
  });

  it('does not repeat it a second time', async () => {
    const a = openTab();
    await a.tab.refresh();
    for (let i = 0; i < 5; i++) backend.beforeNext(LOGIN, () => problem(403, 'CSRF_TOKEN_INVALID'));

    await expect(a.login('an@example.test')).rejects.toMatchObject({ code: 'CSRF_TOKEN_INVALID' });

    expect(count(`POST ${LOGIN}`)).toBe(2);
    expect(a.who()).toBe('anonymous');
  });

  it('sends nothing when the browser keeps no cookies', async () => {
    const a = openTab();
    vi.spyOn(document, 'cookie', 'get').mockReturnValue('');

    await expect(a.login('an@example.test')).rejects.toMatchObject({ reason: 'no-token' });
    await expect(a.tab.send(post(DATA, 204))).rejects.toMatchObject({ reason: 'no-token' });

    expect(backend.log.filter((line) => line.startsWith('POST'))).toEqual([]);
  });

  it('finds out after a lost answer that the login has worked, without repeating it', async () => {
    const a = openTab();
    await a.tab.refresh();
    backend.afterNext(LOGIN, () => {
      throw new LostAnswer();
    });

    await expect(a.login('an@example.test')).rejects.toMatchObject({ kind: 'unreachable' });

    expect(count(`POST ${LOGIN}`)).toBe(1);
    expect(count(`GET ${ME}`)).toBe(2);
  });

  it('asks the server after an error of its own, but not after a refusal', async () => {
    const a = openTab();
    await a.tab.refresh();
    backend.beforeNext(LOGIN, () => problem(500, 'INTERNAL_ERROR'));
    await expect(a.login('an@example.test')).rejects.toBeDefined();
    expect(count(`GET ${ME}`)).toBe(2);

    backend.beforeNext(LOGIN, () => problem(401, 'INVALID_CREDENTIALS'));
    await expect(a.login('an@example.test')).rejects.toBeDefined();
    expect(count(`GET ${ME}`)).toBe(2);
    expect(count(`POST ${LOGIN}`)).toBe(2);
  });

  it('does not call a logout without an answer a success', async () => {
    const a = openTab();
    await a.login('an@example.test');
    a.queries.setQueryData(['addresses'], 'private');
    backend.beforeNext(LOGOUT, () => problem(500, 'INTERNAL_ERROR'));
    backend.beforeNext(ME, () => problem(500, 'INTERNAL_ERROR'));

    await expect(a.logout()).rejects.toBeDefined();

    expect(a.tab.present).toEqual({ status: 'unavailable', logoutUnconfirmed: true });
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    await a.tab.refresh();
    expect(a.who()).toBe('An');
  });

  it('keeps the user when only the check in the background fails', async () => {
    const a = openTab();
    await a.login('an@example.test');
    a.queries.setQueryData(['addresses'], 'private');
    backend.beforeNext(ME, () => problem(503, 'UNAVAILABLE'));

    await a.tab.refresh();

    expect(a.who()).toBe('An');
    expect(a.queries.getQueryData(['addresses'])).toBe('private');
  });

  it('does not keep the user when the check fails and the session may be another one', async () => {
    const a = openTab();
    await a.login('an@example.test');
    setCsrfCookie('another-token-of-somebody');
    backend.beforeNext(ME, () => problem(503, 'UNAVAILABLE'));

    await a.tab.refresh();

    expect(a.tab.present).toEqual({ status: 'unavailable', logoutUnconfirmed: false });
  });

  it('does not take a failed first check for a guest', async () => {
    const a = openTab();
    backend.beforeNext(ME, () => problem(503, 'UNAVAILABLE'));

    await expect(a.tab.refresh()).resolves.toEqual({
      status: 'unavailable',
      logoutUnconfirmed: false,
    });
  });

  it('removes data of the user with the session, but not public data', async () => {
    const a = openTab();
    await a.login('an@example.test');
    a.queries.setQueryData(['addresses'], 'private');
    await a.queries.query({
      queryKey: ['categories'],
      queryFn: () => 'public',
      meta: { public: true },
    });

    await a.logout();

    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    expect(a.queries.getQueryData(['categories'])).toBe('public');
  });

  it.each([{ locks: undefined }, { channel: undefined }])(
    'refuses to work without protection between tabs: %o',
    async (missing) => {
      if ('locks' in missing) vi.stubGlobal('navigator', {});
      else {
        const { BroadcastChannel: channel } = globalThis;
        Reflect.deleteProperty(globalThis, 'BroadcastChannel');
        try {
          await expectRefusal();
        } finally {
          globalThis.BroadcastChannel = channel;
        }
        return;
      }
      await expectRefusal();

      async function expectRefusal() {
        const a = openTab();
        expect(a.tab.present).toEqual({ status: 'unsupported' });
        await expect(a.login('an@example.test')).rejects.toMatchObject({ reason: 'unsupported' });
        await a.tab.refresh();
        expect(a.tab.present).toEqual({ status: 'unsupported' });
        expect(backend.log).toEqual([]);
      }
    },
  );
});

describe('two tabs', () => {
  it('log in at the same time: one after the other, and the second one does not replace the first', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.tab.refresh();
    await b.tab.refresh();
    const first = gate();
    backend.beforeNext(LOGIN, async () => {
      await first.step();
      return undefined;
    });

    const loginA = a.login('an@example.test');
    const loginB = b.login('binh@example.test');
    const refused = expect(loginB).rejects.toMatchObject({ reason: 'changed' });
    await first.arrived;
    first.open();
    await loginA;
    await refused;

    expect(count(`POST ${LOGIN}`)).toBe(1);
    expect([a.who(), b.who()]).toEqual(['An', 'An']);
  });

  it('a slow check cannot bring back the user after a logout elsewhere', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await vi.waitFor(() => {
      expect(b.who()).toBe('An');
    });
    const slow = gate();
    backend.afterNext(ME, slow.step);

    const check = b.tab.refresh();
    await slow.arrived;
    const logout = a.logout();
    slow.open();
    await Promise.all([check, logout]);

    expect(a.who()).toBe('anonymous');
    await vi.waitFor(() => {
      expect(b.who()).toBe('anonymous');
    });
  });

  it('follow each other through logout and login as somebody else', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await vi.waitFor(() => {
      expect(b.who()).toBe('An');
    });
    b.queries.setQueryData(['addresses'], 'of An');

    await a.logout();
    await vi.waitFor(() => {
      expect(b.who()).toBe('anonymous');
    });
    await b.login('binh@example.test');

    await vi.waitFor(() => {
      expect([a.who(), b.who()]).toEqual(['Bình', 'Bình']);
    });
    expect(b.queries.getQueryData(['addresses'])).toBeUndefined();
  });

  it('a change that A has started never acts on B', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    // This tab hears nothing, as if the message were late.
    a.tab.close();
    await b.tab.refresh();
    await b.logout();
    await b.login('binh@example.test');

    await expect(a.tab.send(post(DATA, 204))).rejects.toMatchObject({ reason: 'changed' });

    expect(backend.changed).toEqual([]);
    expect(a.who()).toBe('Bình');
  });

  it('a logout that A has started does not log B out', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    a.tab.close();
    await b.tab.refresh();
    await b.logout();
    await b.login('binh@example.test');

    await expect(a.logout()).rejects.toMatchObject({ reason: 'changed' });

    expect(jar.session).toBeDefined();
    expect(a.who()).toBe('Bình');
  });

  it('the token protects B even if the cookies change between the check and the server', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    const old = document.cookie.replace('XSRF-TOKEN=', '');
    a.tab.close();
    await b.tab.refresh();
    await b.logout();
    await b.login('binh@example.test');

    // The request itself, with the token that belonged to A.
    await expect(post(DATA, 204)(old)).rejects.toMatchObject({ code: 'CSRF_TOKEN_INVALID' });
    expect(backend.changed).toEqual([]);
  });

  it('work of an old session does not continue in a new session of the same account', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    a.tab.close();
    a.queries.setQueryData(['addresses'], 'old');
    await b.tab.refresh();
    await b.logout();
    await b.login('an@example.test');

    await expect(a.tab.send(post(DATA, 204))).rejects.toMatchObject({ reason: 'changed' });

    expect(backend.changed).toEqual([]);
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    await a.tab.send(post(DATA, 204));
    expect(backend.changed).toEqual(['an@example.test']);
  });

  it('a late answer of the old session is thrown away', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    const answer = Promise.withResolvers<string>();

    const reading = a.tab.read(() => answer.promise);
    const refused = expect(reading).rejects.toMatchObject({ reason: 'changed' });
    await b.logout();
    await b.login('binh@example.test');
    answer.resolve('address of An');

    await refused;
  });

  it('a late 401 of the old session does not log the new one out', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    const late = gate();
    backend.beforeNext(DATA, async () => {
      await late.step();
      return problem(401, 'UNAUTHENTICATED');
    });

    const change = a.tab.send(post(DATA, 204));
    const refused = expect(change).rejects.toMatchObject({ code: 'UNAUTHENTICATED' });
    await late.arrived;
    late.open();
    await refused;

    expect(a.who()).toBe('An');
    await b.tab.refresh();
    expect(b.who()).toBe('An');
  });

  it('changes of data run together, and a change of the session waits for them', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    const [one, two] = [gate(), gate()];
    for (const { step } of [one, two]) {
      backend.beforeNext(DATA, async () => {
        await step();
        return undefined;
      });
    }

    const changes = [a.tab.send(post(DATA, 204)), b.tab.send(post(DATA, 204))];
    await Promise.all([one.arrived, two.arrived]);
    const logout = a.logout();
    one.open();
    two.open();
    await Promise.all([...changes, logout]);

    expect(backend.changed).toHaveLength(2);
    expect(backend.log.findLastIndex((line) => line.startsWith(`POST ${DATA}`))).toBeLessThan(
      backend.log.findIndex((line) => line.startsWith(`POST ${LOGOUT}`)),
    );
  });

  it('both need a new token at the same time without waiting for each other for ever', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    for (let i = 0; i < 2; i++) backend.beforeNext(DATA, () => problem(403, 'CSRF_TOKEN_INVALID'));

    await Promise.all([a.tab.send(post(DATA, 204)), b.tab.send(post(DATA, 204))]);

    expect(backend.changed).toHaveLength(2);
  });

  it('one gives up when the other one does not finish', async () => {
    const [a, b] = [openTab(), openTab(20)];
    const stuck = gate();
    backend.beforeNext(ME, async () => {
      await stuck.step();
      return undefined;
    });
    const check = a.tab.refresh();
    await stuck.arrived;

    await expect(b.login('an@example.test')).rejects.toMatchObject({ reason: 'busy' });
    await expect(b.tab.refresh()).resolves.toEqual({
      status: 'unavailable',
      logoutUnconfirmed: false,
    });

    stuck.open();
    await check;
    expect(count(`POST ${LOGIN}`)).toBe(0);
  });

  it('stay logged in when one of them changes the password, which replaces the session', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    b.tab.close();
    const before = jar.session;

    await a.tab.change((send) => send(post('/api/v1/me/password', 204, PASSWORDS)));
    expect(jar.session).not.toBe(before);
    await expect(b.tab.send(post(DATA, 204))).rejects.toMatchObject({ reason: 'changed' });
    await b.tab.send(post(DATA, 204));

    expect([a.who(), b.who()]).toEqual(['An', 'An']);
    expect(backend.changed).toEqual(['an@example.test']);
  });
});

describe('work that belongs to an account', () => {
  const AN = 'id-an@example.test';
  const BINH = 'id-binh@example.test';

  it('is not sent for another account, although the session is known and good', async () => {
    const a = openTab();
    await a.login('binh@example.test');
    backend.log.length = 0;
    const read = () => getJson(DATA, { parse: parseUser });
    const refusal = { reason: 'changed' };

    await expect(a.tab.send(post(DATA, 204), { account: AN })).rejects.toMatchObject(refusal);
    await expect(a.tab.read(read, { account: AN })).rejects.toMatchObject(refusal);
    await expect(
      a.tab.change((send) => send(post(LOGOUT, 204)), { account: AN }),
    ).rejects.toMatchObject(refusal);
    expect(backend.log).toEqual([]);

    await a.tab.send(post(DATA, 204), { account: BINH });
    expect(backend.changed).toEqual(['binh@example.test']);
  });

  it('is read again by all tabs when it changes the user, without a new session', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    const [numberA, numberB] = [a.tab.number, b.tab.number];

    const rename = (csrfToken: string) =>
      sendJson('PATCH', '/api/v1/me', 200, {
        csrfToken,
        body: { displayName: 'An Nhiên' },
        parse: parseUser,
      });
    await a.tab.send(rename, { changesUser: true });

    expect(a.who()).toBe('An Nhiên');
    await vi.waitFor(() => {
      expect(b.who()).toBe('An Nhiên');
    });
    expect([a.tab.number, b.tab.number]).toEqual([numberA, numberB]);
  });

  it('says that the user may be an old one when reading again fails, until a reading works', async () => {
    const a = openTab();
    await a.login('an@example.test');
    const number = a.tab.number;
    const user = { displayName: 'An' };
    backend.beforeNext(ME, () => problem(500, 'INTERNAL_ERROR'));
    await a.tab.send(post(DATA, 204), { changesUser: true });

    expect(a.tab.present).toMatchObject({ status: 'authenticated', user, isOutdated: true });
    await a.tab.refresh();
    expect(a.tab.present).toMatchObject({ status: 'authenticated', user });
    expect(a.tab.present).not.toHaveProperty('isOutdated');
    expect(a.tab.number).toBe(number);
  });

  it('sends nothing about the user to the other tabs', async () => {
    const heard: unknown[] = [];
    const listener = new BroadcastChannel('cun-session');
    listener.onmessage = ({ data }) => heard.push(data);
    const a = openTab();
    await a.login('an@example.test');
    await a.tab.send(post(DATA, 204), { changesUser: true });

    await vi.waitFor(() => {
      expect(heard).toEqual(['changed', 'changed']);
    });
    listener.close();
  });
});

describe('a password change', () => {
  const change = ({ tab }: ReturnType<typeof openTab>) =>
    tab.change((send) => send(post('/api/v1/me/password', 204, PASSWORDS)), {
      isPasswordChange: true,
    });
  const PATH = '/api/v1/me/password';

  async function loggedIn() {
    const a = openTab();
    await a.login('an@example.test');
    return a;
  }

  it('keeps the lock until the new session is known', async () => {
    const [a, b] = [await loggedIn(), openTab()];
    const slow = gate();
    backend.beforeNext(ME, async () => {
      await slow.step();
      return undefined;
    });
    const changing = change(a);
    await slow.arrived;
    backend.log.length = 0;
    const check = b.tab.refresh();
    await new Promise((done) => setTimeout(done, 30));

    expect(backend.log).toEqual([]);
    slow.open();
    await Promise.all([changing, check]);
    expect([a.who(), b.who()]).toEqual(['An', 'An']);
  });

  it('tells that it has worked although the login is lost, until somebody logs in', async () => {
    const a = await loggedIn();
    backend.afterNext(PATH, () => {
      backend.endSessionsOf('an@example.test');
    });

    await change(a);

    const told = { status: 'anonymous', passwordChange: 'done' };
    expect(a.tab.present).toEqual(told);
    await a.tab.refresh();
    expect(a.tab.present).toEqual(told);
    await a.tab.change((send) =>
      send(post(LOGIN, 200, { email: 'an@example.test', password: PASSWORDS.newPassword })),
    );
    await a.logout();
    expect(a.tab.present).toEqual({ status: 'anonymous' });
  });

  it('tells that it has worked although nobody knows whether the login goes on', async () => {
    const a = await loggedIn();
    backend.beforeNext(ME, () => problem(500, 'INTERNAL_ERROR'));

    await change(a);

    expect(a.tab.present).toEqual({
      status: 'unavailable',
      logoutUnconfirmed: false,
      passwordChange: 'done',
    });
    await a.tab.refresh();
    expect(a.who()).toBe('An');
  });

  it('claims nothing without an answer, and is not repeated', async () => {
    const a = await loggedIn();
    // The password is changed, but neither the answer nor its cookies arrive.
    backend.afterNext(PATH, () => {
      throw new LostAnswer();
    });

    await expect(change(a)).rejects.toMatchObject({ kind: 'unreachable' });

    expect(a.tab.present).toEqual({ status: 'anonymous', passwordChange: 'unclear' });
    expect(count(`POST ${PATH}`)).toBe(1);
  });

  it('that was refused says nothing about the password', async () => {
    const a = await loggedIn();
    backend.beforeNext(PATH, () => problem(400, 'CURRENT_PASSWORD_WRONG'));
    const before = a.tab.number;

    await expect(change(a)).rejects.toMatchObject({ code: 'CURRENT_PASSWORD_WRONG' });
    expect(a.tab.number).toBe(before);

    backend.endSessionsOf('an@example.test');
    await expect(change(a)).rejects.toMatchObject({ code: 'UNAUTHENTICATED' });
    expect(a.tab.present).toEqual({ status: 'anonymous' });
  });
});

/** The rule for every private query: no data without a check that has succeeded (ARCHITECTURE.md, section 6). */
describe('reading data of the user', () => {
  type Tab = ReturnType<typeof openTab>;

  /** The backend answers with the account of the session cookie, so the test sees whose data it is. */
  const readData = ({ tab }: Tab) =>
    tab.read(async () => (await getJson(DATA, { parse: parseUser })).data.email);
  const cached = (tab: Tab, retry = 0) =>
    tab.queries.query({
      queryKey: ['addresses'],
      queryFn: () => readData(tab),
      retry,
      retryDelay: 0,
    });

  /** An is logged in here. This tab hears no messages, as if they were late, and waits only a moment for the lock. */
  async function deafTab() {
    const a = openTab(20);
    await a.login('an@example.test');
    a.tab.close();
    return a;
  }

  async function logInElsewhereAsBinh() {
    const b = openTab();
    await b.tab.refresh();
    await b.logout();
    await b.login('binh@example.test');
  }

  /** Another tab keeps the lock until the returned function is called. */
  async function holdLock() {
    const held = gate();
    const done = navigator.locks.request('cun-session', { mode: 'exclusive' }, held.step);
    await held.arrived;
    return async () => {
      held.open();
      await done;
    };
  }

  it('needs no further request while the session is the same', async () => {
    const a = openTab();
    await a.login('an@example.test');
    backend.log.length = 0;

    await expect(readData(a)).resolves.toBe('an@example.test');
    await expect(cached(a)).resolves.toBe('an@example.test');

    expect(backend.log).toEqual([`GET ${DATA} an`, `GET ${DATA} an`]);
  });

  it('is not sent when the cookie has changed and the lock is not free', async () => {
    const a = await deafTab();
    await logInElsewhereAsBinh();
    const release = await holdLock();

    await expect(readData(a)).rejects.toMatchObject({ reason: 'busy' });
    // Again, now that this tab knows nothing any more.
    await expect(cached(a)).rejects.toBeDefined();

    expect(count(`GET ${DATA}`)).toBe(0);
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    // An may no longer be shown as logged in either.
    expect(a.who()).toBe('unavailable');
    await release();
  });

  it('is not sent when the cookie has changed and GET /auth/me fails, however often it is tried', async () => {
    const a = await deafTab();
    await logInElsewhereAsBinh();
    for (let i = 0; i < 3; i++) backend.beforeNext(ME, () => problem(503, 'UNAVAILABLE'));

    for (let i = 0; i < 3; i++) await expect(cached(a)).rejects.toBeDefined();

    expect(count(`GET ${DATA}`)).toBe(0);
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
  });

  it.each([
    ['the lock is not free', 'busy'],
    ['GET /auth/me fails', 'status'],
    ['the check succeeds', 'free'],
  ])('is thrown away when the session changes meanwhile and %s', async (_, check) => {
    const a = await deafTab();
    const slow = gate();
    backend.afterNext(DATA, slow.step);
    const reading = cached(a);
    const refused = expect(reading).rejects.toBeDefined();
    await slow.arrived;

    await logInElsewhereAsBinh();
    const release = check === 'busy' ? await holdLock() : undefined;
    if (check === 'status') backend.beforeNext(ME, () => problem(503, 'UNAVAILABLE'));
    slow.open();

    await refused;
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    await release?.();
  });

  it('does not bring data of the new account to the page of the old one', async () => {
    const a = await deafTab();
    a.queries.setQueryData(['addresses', 1], 'of An');
    await logInElsewhereAsBinh();

    // A repetition would run in the new session, so it must not happen either.
    await expect(cached(a, 3)).rejects.toBeDefined();

    expect(count(`GET ${DATA}`)).toBe(0);
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    expect(a.queries.getQueryData(['addresses', 1])).toBeUndefined();
    expect(a.who()).toBe('Bình');
    await expect(cached(a)).resolves.toBe('binh@example.test');
  });

  it.each([null, 'short', 'with other characters!'])(
    'checks again when the token in the cookie is %s, and goes on only if that succeeds',
    async (value) => {
      const a = await deafTab();
      setCsrfCookie(value);
      const release = await holdLock();
      await expect(readData(a)).rejects.toMatchObject({ reason: 'busy' });
      await expect(cached(a)).rejects.toBeDefined();
      expect(count(`GET ${DATA}`)).toBe(0);
      await release();

      await a.tab.refresh();
      await expect(cached(a)).resolves.toBe('an@example.test');
    },
  );

  it('is not sent before the session is known, also without any token', async () => {
    await deafTab();
    setCsrfCookie(null);
    const release = await holdLock();

    // Neither the cookie nor the memory of the new tab has a token. That they are equal proves nothing.
    await expect(readData(openTab(20))).rejects.toMatchObject({ reason: 'busy' });

    expect(count(`GET ${DATA}`)).toBe(0);
    await release();
  });

  it('starts again after a new session of the same account', async () => {
    const a = await deafTab();
    a.queries.setQueryData(['addresses'], 'old');
    const b = openTab();
    await b.tab.refresh();
    await b.tab.change((send) => send(post('/api/v1/me/password', 204, PASSWORDS)));

    // The address may be the same, but this work was started in a session that has ended.
    await expect(readData(a)).rejects.toMatchObject({ reason: 'changed' });
    expect(a.queries.getQueryData(['addresses'])).toBeUndefined();
    await expect(cached(a)).resolves.toBe('an@example.test');
  });
});

describe('an error code with the wrong status', () => {
  const FORGED = [
    [500, 'CSRF_TOKEN_INVALID', {}],
    [400, 'CSRF_TOKEN_INVALID', {}],
    [401, 'CSRF_TOKEN_INVALID', {}],
    [403, 'CSRF_TOKEN_INVALID', { status: 400 }],
    [403, 'CSRF_TOKEN_INVALID', { requestId: undefined }],
    [403, 'CSRF_TOKEN_INVALID', { requestId: 'another-request' }],
    [403, 'CSRF_TOKEN_INVALID', { title: undefined }],
  ] as const;

  it.each(FORGED)('repeats nothing: %i %s %o', async (status, code, more) => {
    const a = openTab();
    await a.login('an@example.test');
    backend.log.length = 0;
    for (const path of [DATA, LOGOUT]) {
      for (let i = 0; i < 2; i++) backend.beforeNext(path, () => problem(status, code, more));
    }

    const results = [
      await a.tab.send(post(DATA, 204)).catch((error: unknown) => error),
      await a.logout().catch((error: unknown) => error),
    ];

    expect(count(`POST ${DATA}`)).toBe(1);
    expect(count(`POST ${LOGOUT}`)).toBe(1);
    expect(results).toMatchObject([{ kind: 'invalid' }, { kind: 'invalid' }]);
    expect(backend.changed).toEqual([]);
    expect(a.who()).toBe('An');
  });

  it.each([403, 400, 500])('does not take %i UNAUTHENTICATED for a guest', async (status) => {
    const a = openTab();
    await a.login('an@example.test');
    backend.log.length = 0;
    for (let i = 0; i < 2; i++) backend.beforeNext(DATA, () => problem(status, 'UNAUTHENTICATED'));

    const results = [
      await a.tab.send(post(DATA, 204)).catch((error: unknown) => error),
      await a.tab.read(() => getJson(DATA, { parse: parseUser })).catch((error: unknown) => error),
    ];

    // Neither of them is a reason to ask who is logged in.
    expect(count(`GET ${ME}`)).toBe(0);
    expect(results).toMatchObject([{ kind: 'invalid' }, { kind: 'invalid' }]);

    backend.beforeNext(ME, () => problem(status, 'UNAUTHENTICATED'));
    await a.tab.refresh();
    expect(a.who()).toBe('An');
  });
});
