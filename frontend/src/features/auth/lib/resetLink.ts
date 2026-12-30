import { useSyncExternalStore } from 'react';

export const RESET_PAGE = '/reset-password';

const FORM = /^#token=([A-Za-z0-9_-]{43})$/;

/** One opened link. It never changes, so work that was started with it cannot reach the link of somebody else. */
export interface ResetLink {
  /** Changes with each opened link. Says nothing about the token. */
  readonly number: number;
  readonly token: string | undefined;
}

/** Only here, never in storage, the history or the state of the router. Gone with the page. */
let present: ResetLink = { number: 0, token: undefined };
const listeners = new Set<() => void>();

/**
 * Takes the token out of the address before anything else sees it. Call it before the router starts: the listener must also be
 * the first one, for a link that is opened in a tab in which CUN is already running.
 */
export function watchResetLink() {
  take();
  window.addEventListener('popstate', take);
  // Browsers differ in which of both they send first when only the part after "#" changes. The second one finds nothing.
  window.addEventListener('hashchange', take);
}

function take() {
  const { pathname, search, hash } = window.location;
  if (!isResetPage(pathname) || hash === '') return;
  present = { number: present.number + 1, token: FORM.exec(hash)?.[1] };
  window.history.replaceState(window.history.state, '', pathname + search);
  listeners.forEach((listener) => {
    listener();
  });
}

/** As the router compares: without regard to capital letters and a slash at the end. */
export function isResetPage(pathname: string): boolean {
  return pathname.replace(/\/$/, '').toLowerCase() === RESET_PAGE;
}

export function resetToken(): string | undefined {
  return present.token;
}

/** The link that was opened last. The page keeps the one with which it was started. */
export function useResetLink(): ResetLink {
  return useSyncExternalStore(subscribe, () => present);
}

/** False after another link was opened or the page was left. Results of this link then belong to nobody. */
export function isPresentLink(link: ResetLink): boolean {
  return link === present;
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

/** Not announced to the page: it still needs its own link to show the end. */
export function forgetResetToken() {
  present = { number: present.number, token: undefined };
}
