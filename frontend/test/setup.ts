import '@testing-library/jest-dom/vitest';
import { cleanup } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, expect } from 'vitest';
import { server } from './server';

// jsdom has no methods for dialogs. Only what CUN needs; that a real browser keeps the focus inside is tested in browser/.
if ('HTMLDialogElement' in globalThis) {
  HTMLDialogElement.prototype.showModal = function () {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function () {
    if (!this.open) return;
    this.open = false;
    setTimeout(() => this.dispatchEvent(new Event('close')));
  };
}

// The client turns every failed fetch into "unreachable", so a forgotten answer could make a test pass by accident.
// Therefore unexpected requests are collected and fail the test at its end.
let unexpected: string[] = [];

beforeAll(() => {
  server.events.on('request:unhandled', ({ request }) => {
    unexpected.push(`${request.method} ${request.url}`);
  });
  server.listen({ onUnhandledFrame: 'error' });
});

afterEach(() => {
  cleanup();
  server.resetHandlers();
  const requests = unexpected;
  unexpected = [];
  expect(requests, 'requests that no test expected').toEqual([]);
});

afterAll(() => {
  server.close();
});
