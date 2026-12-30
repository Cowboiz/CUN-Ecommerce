import type { User } from '../api/generated/types.gen';

/**
 * What this browser knows about the login. The server decides; this only follows it.
 * Before the first answer there is no value yet: "initializing" (useSession).
 */
export type Session =
  | { status: 'anonymous' }
  | { status: 'authenticated'; user: User }
  /** No usable answer. Never treated as logged out. */
  | { status: 'unavailable'; logoutUnconfirmed: boolean }
  /** This browser cannot keep its tabs from disturbing each other, so nobody can log in. */
  | { status: 'unsupported' };

/**
 * - `changed`: this work belongs to a session that is no longer the present one. It was not sent.
 * - `busy`: another tab did not finish in time. It was not sent.
 * - `no-token`: the browser keeps no cookies. It was not sent.
 * - `unsupported`: see Session
 */
export type SessionProblem = 'changed' | 'busy' | 'no-token' | 'unsupported';

export class SessionError extends Error {
  readonly reason: SessionProblem;

  constructor(reason: SessionProblem) {
    super(`Session: ${reason}`);
    this.name = 'SessionError';
    this.reason = reason;
  }
}
