// @vitest-environment node
import { once } from 'node:events';
import { createServer, type RequestListener, type Server } from 'node:http';
import type { AddressInfo } from 'node:net';
import { http, passthrough } from 'msw';
import { afterEach, expect, it, vi } from 'vitest';
import { ApiError, getJson } from '../../src/shared/api/client';
import { server as mocks } from '../server';

/*
 * Real connections to a real server on this computer. A mocked answer cannot show what happens when a connection
 * breaks in the middle, because it never had one.
 */

let backend: Server | undefined;

afterEach(async () => {
  if (!backend?.listening) return;
  backend.closeAllConnections();
  backend.close();
  await once(backend, 'close');
});

/** Starts the server and leads the relative addresses of the client to it. Nothing else is replaced. */
async function start(listener: RequestListener) {
  backend = createServer(listener).listen(0, '127.0.0.1');
  await once(backend, 'listening');
  const origin = `http://127.0.0.1:${String((backend.address() as AddressInfo).port)}`;
  mocks.use(http.all(`${origin}/*`, () => passthrough()));
  const realFetch = globalThis.fetch;
  vi.stubGlobal('fetch', (path: string, init: RequestInit) =>
    realFetch(new URL(path, origin), init),
  );
}

const load = (signal?: AbortSignal) =>
  getJson('/api/v1/example', { parse: (body) => body, ...(signal && { signal }) });

const headers = { 'Content-Type': 'application/json', 'X-Request-ID': 'transport-1' };

it('reads a complete answer, so the failures below are real ones', async () => {
  await start((_, response) => response.writeHead(200, headers).end('{"status":"UP"}'));

  await expect(load()).resolves.toEqual({ data: { status: 'UP' }, requestId: 'transport-1' });
});

it.each([
  ['with a known length', { ...headers, 'Content-Length': '100' }],
  ['in chunks', headers],
])('treats an answer that is cut in the middle as no answer: %s', async (_, sent) => {
  await start((_, response) => {
    // What arrives is valid JSON, so only the broken connection shows that something is missing.
    response.writeHead(200, sent);
    response.write('{"status":"UP"}', () => setTimeout(() => response.destroy(), 20));
  });

  await expect(load()).rejects.toMatchObject({ kind: 'unreachable', status: undefined });
});

it('is unreachable when nothing listens', async () => {
  await start(() => {});
  backend?.close();
  if (backend) await once(backend, 'close');

  await expect(load()).rejects.toMatchObject({ kind: 'unreachable' });
});

it('gives up after 10 seconds without an answer', async () => {
  const realTimeout = AbortSignal.timeout.bind(AbortSignal);
  const timeout = vi.spyOn(AbortSignal, 'timeout').mockImplementation(() => realTimeout(50));
  await start(() => {});

  await expect(load()).rejects.toBeInstanceOf(ApiError);
  expect(timeout).toHaveBeenCalledWith(10_000);
});

it('ends the request when the caller cancels it', async () => {
  const controller = new AbortController();
  let closed: Promise<unknown> | undefined;
  await start((request) => {
    closed = once(request.socket, 'close');
    controller.abort();
  });

  await expect(load(controller.signal)).rejects.toMatchObject({ kind: 'unreachable' });
  await closed;
});
