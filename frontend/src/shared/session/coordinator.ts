import type { Query, QueryClient } from '@tanstack/react-query';
import type { User } from '../api/generated/types.gen';
import { ApiError, hasCode } from '../api/client';
import { readCsrfToken } from '../api/csrf';
import { getCurrentUser } from './currentUser';
import { type Session, SessionError } from './session';

export const SESSION_KEY = ['session'] as const;

const LOCK = 'cun-session';
const CHANNEL = 'cun-session';
/** Each request under the lock ends after 10 seconds at the latest. Only several failures in a row take longer than this. */
const WAIT_MS = 60_000;

const UNKNOWN: Session = { status: 'unavailable', logoutUnconfirmed: false };

/** Sends one request with the CSRF token of the session for which the work was started. */
type Request<T> = (csrfToken: string) => Promise<T>;
type Send = <T>(request: Request<T>) => Promise<T>;

/**
 * The only way to the login state, for all tabs of this browser together (docs/ARCHITECTURE.md, section 6).
 *
 * - `refresh` and `change` hold the lock alone, `send` shares it. So a login, a logout and the GET /auth/me after them never
 *   overlap with each other or with another change, also not between tabs.
 * - No method takes the lock while it holds it: that would wait for itself. Private methods marked "under the lock" expect it.
 * - The token of a session is stored in it, and the server accepts no other one. This class remembers the token with which it
 *   has read the user, and sends only that one. So a request that was started for account A can never act on account B, even
 *   if the browser has the cookie of B by now. The token itself proves nothing about the person; a different one only means
 *   "ask again".
 */
export class SessionCoordinator {
  private readonly queries: QueryClient;
  private readonly waitMs: number;
  private readonly locks: LockManager | undefined;
  private readonly channel: BroadcastChannel | undefined;
  /** Changes with the account and with each new session of the same account. */
  private generation = 0;
  /** With which the user was read. Only in memory. */
  private token: string | undefined;

  constructor(queries: QueryClient, waitMs = WAIT_MS) {
    this.queries = queries;
    this.waitMs = waitMs;
    // Missing outside of HTTPS and localhost, whatever the type says. A lock for one tab alone would be no protection.
    this.locks = (navigator as { locks?: LockManager }).locks;
    if (!this.locks || !('BroadcastChannel' in globalThis)) {
      this.locks = undefined;
      this.show({ status: 'unsupported' });
      return;
    }
    this.channel = new BroadcastChannel(CHANNEL);
    // The message carries nothing. Whoever hears it asks the server, so a late one cannot bring an old state back.
    this.channel.onmessage = () => {
      void this.refresh();
    };
  }

  close() {
    this.channel?.close();
  }

  /**
   * Asks the server who is logged in. Never fails, so its result does not prove that the server has answered: after a failure
   * it is the state of before. For showing pages only; whatever needs the proof uses reload().
   */
  async refresh(): Promise<Session> {
    try {
      await this.reload();
    } catch {
      // reload() has corrected the state if it is in doubt.
    }
    return this.present ?? UNKNOWN;
  }

  /**
   * For everything that starts, ends or replaces a session: login, logout, password change and reset. Afterwards the user is
   * always read again before the lock is free. Only a refusal by the server needs no such reading, because it changes nothing.
   */
  async change<T>(work: (send: Send) => Promise<T>, { isLogout = false } = {}): Promise<T> {
    const started = this.generation;
    return this.withLock('exclusive', async () => {
      // An object, because the functions below change it.
      const progress = { mayHaveChanged: false };
      const send: Send = async (request) => {
        try {
          return await this.withToken(started, async (token) => {
            const before = progress.mayHaveChanged;
            progress.mayHaveChanged = true;
            try {
              return await request(token);
            } catch (error) {
              if (isRefusal(error)) progress.mayHaveChanged = before;
              throw error;
            }
          });
        } catch (error) {
          // Nobody is logged in any more, which this tab did not know.
          if (hasCode(error, 'UNAUTHENTICATED')) progress.mayHaveChanged = true;
          throw error;
        }
      };
      try {
        return await work(send);
      } finally {
        if (progress.mayHaveChanged) await this.settle(isLogout);
      }
    });
  }

  /** For every other request with a change. These may run at the same time, but not during a change of the session. */
  async send<T>(request: Request<T>): Promise<T> {
    const started = this.generation;
    let refusal: unknown = new SessionError('no-token');
    for (let round = 0; round < 2; round++) {
      // Needs the lock alone, so the shared one must be free again: otherwise both would wait for each other.
      if (round > 0) await this.reload();
      try {
        const result = await this.withLock('shared', async () => {
          this.expect(started);
          const token = readCsrfToken();
          return token !== undefined && token === this.token
            ? { value: await request(token) }
            : undefined;
        });
        if (result) return result.value;
      } catch (error) {
        if (hasCode(error, 'UNAUTHENTICATED')) await this.refresh();
        // The server has not done it, so it may be repeated once.
        if (!hasCode(error, 'CSRF_TOKEN_INVALID')) throw error;
        refusal = error;
      }
    }
    throw refusal;
  }

  /**
   * For reading data of the user. Fails instead of returning data when it is not certain that the session is still the one in
   * which the reading was started, also when that cannot be found out. Rules for queries: docs/ARCHITECTURE.md, section 6.
   */
  async read<T>(request: () => Promise<T>): Promise<T> {
    const started = this.generation;
    await this.confirm(started);
    try {
      const result = await request();
      await this.confirm(started);
      return result;
    } catch (error) {
      if (hasCode(error, 'UNAUTHENTICATED')) await this.refresh();
      throw error;
    }
  }

  /** The state at this moment. Components use useSession(), which also follows it. */
  get present(): Session | undefined {
    return this.queries.getQueryData<Session>(SESSION_KEY);
  }

  /** Whether the browser still has the token with which the user was read. No token at all proves nothing. */
  private get hasOwnToken(): boolean {
    return this.token !== undefined && readCsrfToken() === this.token;
  }

  private async confirm(started: number): Promise<void> {
    // Fails when the server does not answer or another tab keeps the lock.
    if (!this.hasOwnToken) await this.reload();
    this.expect(started);
    if (!this.hasOwnToken) {
      throw new SessionError(readCsrfToken() === undefined ? 'no-token' : 'changed');
    }
  }

  private expect(generation: number) {
    if (this.generation !== generation) throw new SessionError('changed');
  }

  /** Under the lock. Repeats once, and only after the server has said that the first try had no effect. */
  private async withToken<T>(started: number, request: Request<T>): Promise<T> {
    if (!this.hasOwnToken) await this.load();
    try {
      return await request(this.tokenFor(started));
    } catch (error) {
      if (!hasCode(error, 'CSRF_TOKEN_INVALID')) throw error;
      await this.load();
      return await request(this.tokenFor(started));
    }
  }

  private tokenFor(started: number): string {
    this.expect(started);
    const token = readCsrfToken();
    if (token === undefined || token !== this.token) throw new SessionError('no-token');
    return token;
  }

  /** Under the lock. Reads the user and replaces the state. */
  private async load(): Promise<void> {
    let user = await getCurrentUser();
    // The first 401 for a session that has just been ended brings no token. The second one does.
    if (user === null && readCsrfToken() === undefined) user = await getCurrentUser();
    this.follow(user);
  }

  /** Under the lock, after something that may have changed the session. An old state must not survive here. */
  private async settle(isLogout: boolean) {
    // So the same account counts as a new session too, whatever the cookies say.
    this.token = undefined;
    try {
      await this.load();
    } catch {
      this.end({ status: 'unavailable', logoutUnconfirmed: isLogout });
    }
    this.channel?.postMessage('changed');
  }

  /** Asks the server, and fails if there is no answer, also when another tab has not freed the lock in time. */
  private async reload(): Promise<void> {
    try {
      await this.withLock('exclusive', () => this.load());
    } catch (error) {
      // A failed check is no reason to throw a page away, as long as nothing says that the session has changed.
      const known = this.present;
      if (!known || (known.status === 'authenticated' && !this.hasOwnToken)) this.end(UNKNOWN);
      throw error;
    }
  }

  private follow(user: User | null) {
    const token = readCsrfToken();
    const known = this.present;
    const knownId = known?.status === 'authenticated' ? known.user.id : undefined;
    // For a guest a new token means nothing.
    const isSame =
      user === null ? knownId === undefined : user.id === knownId && token === this.token;
    this.token = token;
    const session: Session = user ? { status: 'authenticated', user } : { status: 'anonymous' };
    if (isSame) this.show(session);
    else this.end(session);
  }

  /** The session of before is over: nothing of it may stay or come back. */
  private end(next: Session) {
    this.generation++;
    if (next.status === 'unavailable') this.token = undefined;
    // Everything counts as private unless it says otherwise, so a forgotten mark cannot show data of somebody else.
    const isPrivate = {
      predicate: ({ meta, queryKey }: Query) =>
        meta?.public !== true && queryKey[0] !== SESSION_KEY[0],
    };
    void this.queries.cancelQueries(isPrivate);
    this.queries.removeQueries(isPrivate);
    this.show(next);
  }

  private show(session: Session) {
    this.queries.setQueryData<Session>(SESSION_KEY, session);
  }

  private async withLock<T>(mode: LockMode, work: () => Promise<T>): Promise<T> {
    if (!this.locks) throw new SessionError('unsupported');
    const progress = { hasLock: false };
    try {
      // The signal ends only the waiting. The browser frees the lock when the tab closes or crashes.
      return await this.locks.request(
        LOCK,
        { mode, signal: AbortSignal.timeout(this.waitMs) },
        () => {
          progress.hasLock = true;
          return work();
        },
      );
    } catch (error) {
      throw progress.hasLock ? error : new SessionError('busy');
    }
  }
}

/** The server has said no, so nothing has changed. After an error of its own (5xx) that is not certain. */
function isRefusal(error: unknown) {
  return error instanceof ApiError && error.kind === 'problem' && (error.status ?? 500) < 500;
}
