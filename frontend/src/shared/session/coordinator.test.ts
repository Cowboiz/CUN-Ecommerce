import { QueryClient } from '@tanstack/react-query';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { setCsrfCookie, startBrowser } from '../../../test/browser';
import { type FakeBackend, gate, LostAnswer, PASSWORD, problem } from '../../../test/fakeBackend';
import { sendJson } from '../api/client';
import { SessionCoordinator } from './coordinator';

const ME = '/api/v1/auth/me';
const LOGIN = '/api/v1/auth/login';
const LOGOUT = '/api/v1/auth/logout';
const DATA = '/api/v1/me/addresses';

const post = (path: `/api/${string}`, expected: number, body?: unknown) => (csrfToken: string) =>
  sendJson('POST', path, expected, {
    csrfToken,
    body,
    ...(expected === 200 && { parse: (x) => x }),
  });

let backend: FakeBackend;
let jar: { session: string | undefined };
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
});

afterEach(() => {
  tabs.splice(0).forEach((tab) => {
    tab.close();
  });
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

  // The form for it follows in M2-09. This is the part that it will rely on.
  it('stay logged in when one of them changes the password, which replaces the session', async () => {
    const [a, b] = [openTab(), openTab()];
    await a.login('an@example.test');
    await b.tab.refresh();
    b.tab.close();
    const before = jar.session;

    await a.tab.change((send) => send(post('/api/v1/me/password', 204, {})));
    expect(jar.session).not.toBe(before);
    await expect(b.tab.send(post(DATA, 204))).rejects.toMatchObject({ reason: 'changed' });
    await b.tab.send(post(DATA, 204));

    expect([a.who(), b.who()]).toEqual(['An', 'An']);
    expect(backend.changed).toEqual(['an@example.test']);
  });
});
