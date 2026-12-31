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

export interface FakeAddress {
  id: string;
  recipient: string;
  phone: string;
  province: string;
  ward: string;
  street: string;
  isDefault: boolean;
}

type Step = (request: FakeRequest) => FakeAnswer | undefined | Promise<FakeAnswer | undefined>;

const ADDRESSES = '/api/v1/me/addresses';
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
  private readonly addresses = new Map<string, FakeAddress[]>();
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

  /** The default first, then the newest, as in the backend. */
  addressesOf(email: string): FakeAddress[] {
    const all = this.addresses.get(email) ?? [];
    return [...all.filter((it) => it.isDefault), ...all.filter((it) => !it.isDefault).reverse()];
  }

  addAddress(email: string, content: Partial<FakeAddress> = {}): FakeAddress {
    const all = this.addresses.get(email) ?? [];
    const address = {
      recipient: 'Nguyễn Văn An',
      phone: '0912345678',
      province: 'Thành phố Ví Dụ',
      ward: 'Phường Ví Dụ',
      street: 'Số 12, đường Ví Dụ',
      ...content,
      isDefault: content.isDefault === true || all.length === 0,
      id: `00000000-0000-7000-8000-${(++this.count).toString().padStart(12, '0')}`,
    };
    if (address.isDefault) this.clearDefault(email);
    this.addresses.set(email, [...all, address]);
    return address;
  }

  private clearDefault(email: string) {
    for (const address of this.addresses.get(email) ?? []) address.isDefault = false;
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
      if (session.email === email) {
        this.sessions.delete(id);
        this.revoked.add(id);
      }
  }

  /** Ended by something else than this browser, and not used since. */
  private readonly revoked = new Set<string>();

  async handle(request: FakeRequest): Promise<FakeAnswer> {
    const { method, path } = request;
    const line = `${method} ${path}`;
    const actor = this.sessions.get(request.session ?? '')?.email.split('@')[0] ?? 'guest';
    this.log.push(`${line} ${actor}`);
    const concernsSession =
      /\/(auth\/(me|login|logout|register|password-resets)|me\/password)$/.test(path);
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
      if (session && request.path === ADDRESSES) {
        return { status: 200, body: { items: this.addressesOf(session.email) } };
      }
      if (session && account) {
        return {
          status: 200,
          body: account.user,
          ...(request.csrfCookie === session.csrf ? {} : { csrfCookie: session.csrf }),
        };
      }
      // Never deletes the cookie: late, that would end the session after it (SessionCsrfTests.java). The first answer brings
      // no token, the next one brings that of a guest.
      if (this.revoked.delete(request.session ?? '')) return unauthenticated;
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
        if (!session || !account) return { ...unauthenticated, session: null };
        if (body.currentPassword !== account.password) {
          return problem(400, 'CURRENT_PASSWORD_WRONG');
        }
        account.password = body.newPassword ?? '';
        this.endSessionsOf(session.email);
        return { status: 204, ...this.newSession(session.email) };
      default:
        if (!session) return { ...unauthenticated, session: null };
        this.changed.push(session.email);
        if (request.path === '/api/v1/me' && account) {
          account.user = { ...account.user, displayName: body.displayName ?? '' };
          return { status: 200, body: account.user };
        }
        return request.path.startsWith(ADDRESSES)
          ? this.changeAddress(request, session.email)
          : { status: 204 };
    }
  }

  private changeAddress({ method, path, body }: FakeRequest, email: string): FakeAnswer {
    const all = this.addresses.get(email) ?? [];
    const content = body as Omit<FakeAddress, 'id'>;
    if (method === 'POST') {
      return all.length >= 20
        ? problem(409, 'ADDRESS_LIMIT_REACHED')
        : { status: 201, body: this.addAddress(email, content) };
    }
    const address = all.find(({ id }) => path === `${ADDRESSES}/${id}`);
    if (!address) return problem(404, 'NOT_FOUND');
    if (method === 'DELETE') {
      this.addresses.set(
        email,
        all.filter((other) => other !== address),
      );
      return { status: 204 };
    }
    if (content.isDefault) this.clearDefault(email);
    return { status: 200, body: Object.assign(address, content, { id: address.id }) };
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
