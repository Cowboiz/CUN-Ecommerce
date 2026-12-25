import { http, HttpResponse, type HttpResponseResolver } from 'msw';
import { setupServer } from 'msw/node';

export const HEALTH_URL = '*/api/actuator/health';
export const REQUEST_ID = 'test-request-1';

export interface Answer {
  status: number;
  /** null sends no such header. */
  contentType?: string | null;
  requestId?: string | null;
  /** Text is sent as it is, everything else as JSON. */
  body: unknown;
}

/** Builds an answer as the backend sends it, or deliberately wrong. */
export function answer({
  status,
  contentType = 'application/json',
  requestId = REQUEST_ID,
  body,
}: Answer) {
  const headers = new Headers();
  if (requestId !== null) headers.set('X-Request-ID', requestId);
  // As bytes, because fetch would add a content type of its own to text.
  const bytes = new TextEncoder().encode(typeof body === 'string' ? body : JSON.stringify(body));
  if (contentType !== null) headers.set('Content-Type', contentType);
  return new HttpResponse(bytes, { status, headers });
}

export const up = () => answer({ status: 200, body: { status: 'UP' } });
export const down = () => answer({ status: 503, body: { status: 'DOWN' } });

/** No default answers: a test says what the backend does, and any other request fails the test (see setup.ts). */
export const server = setupServer();

export function backendAnswers(resolver: HttpResponseResolver) {
  server.use(http.get(HEALTH_URL, resolver));
}
