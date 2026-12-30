const TOKEN = /^[A-Za-z0-9_-]{16,128}$/;

/**
 * The present value of the cookie XSRF-TOKEN, or undefined if it is missing, malformed or cannot be read.
 * Call it immediately before each use: another tab can change it at any time.
 */
export function readCsrfToken(): string | undefined {
  for (const cookie of document.cookie.split(';')) {
    const [name, value] = cookie.trim().split('=');
    if (name === 'XSRF-TOKEN' && value !== undefined && TOKEN.test(value)) return value;
  }
  return undefined;
}
