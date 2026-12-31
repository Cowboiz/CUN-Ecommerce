import type { User } from '../api/generated/types.gen';

/**
 * What this browser knows about the login. The server decides; this only follows it.
 * Before the first answer there is no value yet: "initializing" (useSession).
 */
export type Session =
  | { status: 'anonymous'; passwordChange?: PasswordChange }
  | {
      status: 'authenticated';
      user: User;
      /** A change of the user was sent, but reading the user again has failed. Until the next reading, the name may be an old one. */
      isOutdated?: true;
    }
  /** No usable answer. Never treated as logged out. */
  | { status: 'unavailable'; logoutUnconfirmed: boolean; passwordChange?: PasswordChange }
  /** This browser cannot keep its tabs from disturbing each other, so nobody can log in. */
  | { status: 'unsupported' };

/**
 * The password was changed here, but the login did not survive that, or nobody knows it. Stays until somebody logs in, because
 * the page of the form is gone. `unclear`: no usable answer, so perhaps the old password is still the right one.
 */
export type PasswordChange = 'done' | 'unclear';

/**
 * A change that fails with one of these was not sent. A reading may have been sent, but its answer was thrown away.
 *
 * - `changed`: this work belongs to a session that is no longer the present one
 * - `busy`: another tab did not finish in time
 * - `no-token`: the browser keeps no cookies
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
