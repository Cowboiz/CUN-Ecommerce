import { useSyncExternalStore } from 'react';

export const RESET_PAGE = '/reset-password';

const FORM = /^#token=([A-Za-z0-9_-]{43})$/;

/** Only here, never in storage, the history or the state of the router. Gone with the page. */
let token: string | undefined;
let links = 0;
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
  token = FORM.exec(hash)?.[1];
  links++;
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
  return token;
}

/** Changes with each opened link, so the page knows that it has to start again. Says nothing about the token. */
export function useResetLinkNumber(): number {
  return useSyncExternalStore(subscribe, () => links);
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => listeners.delete(listener);
}

export function forgetResetToken() {
  token = undefined;
}
