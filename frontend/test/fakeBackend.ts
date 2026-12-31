/**
 * The rules of the backend for accounts, sessions and CSRF tokens (docs/API_CONTRACT.md), without HTTP. Tests in jsdom and in real
 * browsers put it behind MSW or a server. It is a model: that the real backend behaves like this is proven by its own
 * tests and by browser/system.spec.ts.
 */
export interface FakeRequest {
  method: string;
  path: string;
  session: string | undefined;
  csrfCookie: string | undefined;
  csrfHeader: string | undefined;
  body: unknown;
}

export interface FakeAnswer {
  status: number;
  body?: unknown;
  headers?: Record<string, string>;
  /** null removes the cookie. */
  session?: string | null;
  csrfCookie?: string | null;
}

export interface FakeUser {
  id: string;
  email: string;
  displayName: string;
  roles: string[];
}

type Step = (request: FakeRequest) => FakeAnswer | undefined | Promise<FakeAnswer | undefined>;

const LINK_LENGTH = 43;
export const REQUEST_ID = 'test-request-1';
export const RESET_TOKEN = 'R'.repeat(LINK_LENGTH);
/** A second link, of another account. */
export const OTHER_RESET_TOKEN = 'S'.repeat(LINK_LENGTH);
export const PASSWORD = 'correct horse battery';
export const NEW_PASSWORD = 'another horse battery';

/** Thrown by a step: the connection breaks, whatever the backend has done. */
export class LostAnswer extends Error {}

export class FakeBackend {
  readonly accounts = new Map<string, { user: FakeUser; password: string }>();
  /** What has reached the backend, with the account that it acted for. */
  readonly log: string[] = [];
  /** Requests that change the session, or read it, while another one of them was not finished. */
  readonly overlaps: string[] = [];
  /** Accounts that a change of data has reached. */
  readonly changed: string[] = [];
  private readonly sessions = new Map<string, { email: string; csrf: string }>();
  private readonly links = new Map([
    [RESET_TOKEN, 'binh@example.test'],
    [OTHER_RESET_TOKEN, 'an@example.test'],
  ]);
  private readonly before: { path: string; step: Step }[] = [];
  private readonly after: { path: string; step: () => unknown }[] = [];
  private readonly running = new Set<string>();
  private count = 0;

  constructor() {
    this.addAccount('an@example.test', 'An');
    this.addAccount('binh@example.test', 'Bình');
  }

  addAccount(email: string, displayName: string, password = PASSWORD) {
    const user = { id: `id-${email}`, email, displayName, roles: ['CUSTOMER'] };
    this.accounts.set(email, { user, password });
    return user;
  }

  /** Runs once before the next request to this path. An answer replaces the one of the backend, which then does nothing. */
  beforeNext(path: string, step: Step) {
    this.before.push({ path, step });
  }

  /** Runs once after the backend has done the next request to this path, but before it answers. */
  afterNext(path: string, step: () => unknown) {
    this.after.push({ path, step });
  }

  endSessionsOf(email: string) {
    for (const [id, session] of this.sessions)
      if (session.email === email) this.sessions.delete(id);
  }

  async handle(request: FakeRequest): Promise<FakeAnswer> {
    const { method, path } = request;
    const line = `${method} ${path}`;
    const actor = this.sessions.get(request.session ?? '')?.email.split('@')[0] ?? 'guest';
    this.log.push(`${line} ${actor}`);
    const concernsSession = /\/(me|login|logout|register|password|password-resets)$/.test(path);
    if (concernsSession) {
      if (this.running.size > 0) this.overlaps.push(`${line} during ${[...this.running].join()}`);
      this.running.add(line);
    }
    try {
      const replaced = await takeNext(this.before, path)?.step(request);
      const answer = replaced ?? this.act(request);
      await takeNext(this.after, path)?.step();
      return answer;
    } finally {
      this.running.delete(line);
    }
  }

  private act(request: FakeRequest): FakeAnswer {
    const session = this.sessions.get(request.session ?? '');
    const account = session && this.accounts.get(session.email);
    if (request.method === 'GET') {
      if (session && account) {
        return {
          status: 200,
          body: account.user,
          ...(request.csrfCookie === session.csrf ? {} : { csrfCookie: session.csrf }),
        };
      }
      // An ended session only loses its cookie. The next request brings the token for a guest.
      if (request.session !== undefined) return { ...unauthenticated, session: null };
      return request.csrfCookie === undefined
        ? { ...unauthenticated, csrfCookie: this.secret('guest') }
        : unauthenticated;
    }
    const expected = session ? session.csrf : request.csrfCookie;
    if (expected === undefined || request.csrfHeader !== expected) {
      return problem(403, 'CSRF_TOKEN_INVALID');
    }
    const body = (request.body ?? {}) as Record<string, string>;
    switch (request.path) {
      case '/api/v1/auth/login': {
        const known = this.accounts.get(body.email?.toLowerCase() ?? '');
        if (known?.password !== body.password) return problem(401, 'INVALID_CREDENTIALS');
        this.sessions.delete(request.session ?? '');
        return { status: 200, body: known?.user, ...this.newSession(known?.user.email ?? '') };
      }
      case '/api/v1/auth/logout':
        if (!session) return { ...unauthenticated, session: null };
        this.sessions.delete(request.session ?? '');
        return { status: 204, session: null, csrfCookie: null };
      case '/api/v1/auth/register': {
        const email = body.email?.toLowerCase() ?? '';
        if (this.accounts.has(email)) return problem(409, 'EMAIL_TAKEN');
        return { status: 201, body: this.addAccount(email, body.displayName ?? '', body.password) };
      }
      case '/api/v1/auth/password-reset-requests':
        return { status: 202 };
      case '/api/v1/auth/password-resets': {
        const email = this.links.get(body.token ?? '');
        const known = this.accounts.get(email ?? '');
        if (!known || email === undefined) return problem(400, 'RESET_LINK_INVALID');
        this.links.delete(body.token ?? '');
        known.password = body.newPassword ?? '';
        this.endSessionsOf(email);
        return { status: 204 };
      }
      case '/api/v1/me/password':
        if (!session) return { ...unauthenticated, session: null };
        this.endSessionsOf(session.email);
        return { status: 204, ...this.newSession(session.email) };
      default:
        if (!session) return { ...unauthenticated, session: null };
        this.changed.push(session.email);
        return { status: 204 };
    }
  }

  private newSession(email: string) {
    const session = this.secret('session');
    this.sessions.set(session, { email, csrf: this.secret('token') });
    return { session, csrfCookie: null };
  }

  private secret(kind: string) {
    return `${kind}-${(++this.count).toString()}`.padEnd(32, '0');
  }
}

export function problem(status: number, code: string, more: object = {}): FakeAnswer {
  return {
    status,
    headers: { 'Content-Type': 'application/problem+json', 'X-Request-ID': REQUEST_ID },
    // The texts are only here to prove that no page shows them.
    body: {
      type: 'about:blank',
      instance: '/api',
      title: 'raw-title',
      status,
      detail: 'raw-detail',
      code,
      requestId: REQUEST_ID,
      ...more,
    },
  };
}

const unauthenticated = problem(401, 'UNAUTHENTICATED');

function takeNext<T extends { path: string }>(steps: T[], path: string): T | undefined {
  const index = steps.findIndex((step) => step.path === path);
  return index < 0 ? undefined : steps.splice(index, 1)[0];
}

/** A step that waits until the test says "go", and tells when a request has arrived there. */
export function gate() {
  const arrived = Promise.withResolvers<undefined>();
  const opened = Promise.withResolvers<undefined>();
  return {
    arrived: arrived.promise,
    open: () => {
      opened.resolve(undefined);
    },
    step: () => {
      arrived.resolve(undefined);
      return opened.promise;
    },
  };
}
