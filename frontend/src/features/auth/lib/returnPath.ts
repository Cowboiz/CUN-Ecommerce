export const ACCOUNT = '/account/profile';

/** Letters without accents, digits, "-" and "_" between single slashes, then perhaps parameters. No "." and no "%" in the path. */
const PATH = /^(\/[A-Za-z0-9_-]+)+\/?(\?[A-Za-z0-9_.~=&+%-]*)?$/;
/** Would lead in a circle or start something. */
const NEVER = ['login', 'register', 'forgot-password', 'reset-password', 'api'];

/**
 * Where to go after the login. "next" comes from the address, so anybody can write it into a link. Only what is certainly a
 * page of CUN is used; everything doubtful leads to the account page. The result is built from the checked parts.
 */
export function returnPath(next: string | null): string {
  if (next === null || next.length > 300 || !PATH.test(next)) return ACCOUNT;
  const { origin } = window.location;
  // Cannot fail and cannot leave the origin after the pattern above. The browser has the last word all the same.
  const url = URL.canParse(next, origin) ? new URL(next, origin) : undefined;
  if (url?.origin !== origin) return ACCOUNT;
  // The router ignores the difference between capital and small letters.
  const area = url.pathname.split('/')[1]?.toLowerCase() ?? '';
  return NEVER.includes(area) ? ACCOUNT : url.pathname + url.search;
}

/** Address of the login page that leads back to "path". */
export function loginPath(path: string): string {
  return `/login${nextParameter(path)}`;
}

/** Carries the destination from one page to the next, already checked. */
export function nextParameter(next: string | null): string {
  const path = returnPath(next);
  return path === ACCOUNT ? '' : `?next=${encodeURIComponent(path)}`;
}
