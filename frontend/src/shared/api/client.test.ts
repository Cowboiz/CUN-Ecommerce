import { http, HttpResponse } from 'msw';
import { describe, expect, it, vi } from 'vitest';
import { answer, REQUEST_ID, server, type Answer } from '../../../test/server';
import { ApiError, getJson, isRecord } from './client';

const SECRET = 'sensitive-value';
const PROBLEM = 'application/problem+json';

const problem = {
  type: 'about:blank',
  title: 'Unauthorized',
  status: 401,
  detail: 'Log in to continue.',
  instance: '/api/v1/example',
  code: 'UNAUTHENTICATED',
  requestId: REQUEST_ID,
};

function without(member: keyof typeof problem) {
  return Object.fromEntries(Object.entries(problem).filter(([name]) => name !== member));
}

const problemAnswer = (change: Partial<Answer>): Answer => ({
  status: 401,
  contentType: PROBLEM,
  body: problem,
  ...change,
});

const parseName = (body: unknown) =>
  isRecord(body) && typeof body.name === 'string' ? body.name : undefined;

function backendSends(sent: Answer) {
  server.use(http.get('*/api/v1/example', () => answer(sent)));
}

async function failure(options?: { signal?: AbortSignal }): Promise<ApiError> {
  const error: unknown = await getJson('/api/v1/example', { parse: parseName, ...options }).then(
    () => undefined,
    (reason: unknown) => reason,
  );
  if (!(error instanceof ApiError)) throw new Error('getJson did not fail with an ApiError');
  return error;
}

/** All fields, so that an additional one that keeps the answer is noticed. */
const fields = (error: ApiError): unknown => Object.fromEntries(Object.entries(error));

/** Everything that a console or an error report could show, except the checked code and request ID. */
const visible = (error: ApiError) => [error.message, error.stack, String(error)].join('\n');

describe('a good answer', () => {
  it('returns the checked data and the request ID', async () => {
    backendSends({ status: 200, body: { name: 'CUN' } });

    await expect(getJson('/api/v1/example', { parse: parseName })).resolves.toEqual({
      data: 'CUN',
      requestId: REQUEST_ID,
    });
  });

  it.each([
    ['missing', null],
    ['malformed', `a ${SECRET}`],
    ['too short', 'abc1234'],
    ['too long', 'a'.repeat(65)],
  ])('leaves out a request ID that is %s', async (_, requestId) => {
    backendSends({ status: 200, requestId, body: { name: 'CUN' } });

    await expect(getJson('/api/v1/example', { parse: parseName })).resolves.toEqual({
      data: 'CUN',
      requestId: undefined,
    });
  });
});

describe('an error in the agreed format', () => {
  it.each<[string, Partial<Answer>, string]>([
    ['as the backend sends it', {}, 'UNAUTHENTICATED'],
    [
      'with charset and capitals in the media type',
      { contentType: 'Application/Problem+JSON; charset=utf-8' },
      'UNAUTHENTICATED',
    ],
    ['without detail', { body: without('detail') }, 'UNAUTHENTICATED'],
    ['with detail null', { body: { ...problem, detail: null } }, 'UNAUTHENTICATED'],
    [
      'with a business code and more members',
      { status: 409, body: { ...problem, status: 409, code: 'OUT_OF_STOCK', items: [{}] } },
      'OUT_OF_STOCK',
    ],
    [
      'with status 500',
      { status: 500, body: { ...problem, status: 500, code: 'INTERNAL_ERROR' } },
      'INTERNAL_ERROR',
    ],
  ])('is a problem: %s', async (_, change, code) => {
    const sent = problemAnswer(change);
    backendSends(sent);

    expect(fields(await failure())).toEqual({
      name: 'ApiError',
      kind: 'problem',
      status: sent.status,
      code,
      requestId: REQUEST_ID,
    });
  });

  it('never puts the code or the detail into the message', async () => {
    const body = { ...problem, code: 'SENSITIVE_VALUE', detail: SECRET, title: SECRET };
    backendSends(problemAnswer({ body }));

    const error = await failure();

    expect(error.message).toBe('API request failed: problem');
    expect(visible(error)).not.toMatch(/sensitive.value/i);
    expect(JSON.stringify(error)).not.toContain(SECRET);
  });
});

describe('an answer that breaks the contract', () => {
  it.each<[string, Partial<Answer>]>([
    ['only a code', { body: { code: 'UNAUTHENTICATED' } }],
    [
      'only a code, as ordinary JSON',
      { contentType: 'application/json', body: { code: 'UNAUTHENTICATED' } },
    ],
    ['code with other characters', { body: { ...problem, code: `x ${SECRET} <script>` } }],
    ['code too long', { body: { ...problem, code: 'A'.repeat(65) } }],
    ['code is a number', { body: { ...problem, code: 5 } }],
    ['code missing', { body: without('code') }],
    ['status differs', { body: { ...problem, status: 403 } }],
    ['status is text', { body: { ...problem, status: '401' } }],
    ['status missing', { body: without('status') }],
    ['type missing', { body: without('type') }],
    ['type is a number', { body: { ...problem, type: 1 } }],
    ['title missing', { body: without('title') }],
    ['instance missing', { body: without('instance') }],
    ['detail is an object', { body: { ...problem, detail: { text: SECRET } } }],
    ['request ID differs from the header', { body: { ...problem, requestId: 'another-id-1' } }],
    ['request ID missing in the body', { body: without('requestId') }],
    ['sent as application/json', { contentType: 'application/json' }],
    ['sent as text/html', { contentType: 'text/html' }],
    ['without content type', { contentType: null }],
    ['problem with status 200', { status: 200, body: { ...problem, status: 200 } }],
    ['an array', { body: [problem] }],
    ['null', { body: null }],
    ['broken JSON', { body: `{"code":"${SECRET}` }],
    ['empty', { body: '' }],
    ['HTML with status 200', { status: 200, contentType: 'text/html', body: SECRET }],
    ['empty with status 200', { status: 200, contentType: 'application/json', body: '' }],
    [
      'JSON of another shape',
      { status: 200, contentType: 'application/json', body: { name: [SECRET] } },
    ],
    ['data sent as text', { status: 200, contentType: 'text/plain', body: { name: 'CUN' } }],
  ])('is invalid: %s', async (_, change) => {
    const sent = problemAnswer(change);
    backendSends(sent);

    const error = await failure();

    expect(fields(error)).toEqual({
      name: 'ApiError',
      kind: 'invalid',
      status: sent.status,
      code: undefined,
      requestId: REQUEST_ID,
    });
    expect(visible(error)).not.toContain(SECRET);
  });

  it.each([
    ['malformed', `a ${SECRET}`],
    ['too short', 'abc'],
    ['missing', null],
  ])('is invalid without a request ID when the header is %s', async (_, requestId) => {
    backendSends(problemAnswer({ requestId, body: { ...problem, requestId } }));

    const error = await failure();

    expect(error).toMatchObject({ kind: 'invalid', requestId: undefined });
    expect(visible(error)).not.toContain(SECRET);
  });
});

describe('no answer from the backend', () => {
  it('recognises the error page of a proxy by the missing request ID', async () => {
    backendSends({ status: 502, contentType: 'text/html', requestId: null, body: SECRET });

    expect(await failure()).toMatchObject({ kind: 'unreachable', status: 502, code: undefined });
  });

  it('does not blame the proxy when a request ID is there but malformed', async () => {
    backendSends({ status: 500, contentType: 'text/html', requestId: 'a b', body: SECRET });

    expect(await failure()).toMatchObject({ kind: 'invalid', status: 500, requestId: undefined });
  });

  it('is unreachable when the network fails', async () => {
    server.use(http.get('*/api/v1/example', () => HttpResponse.error()));

    expect(await failure()).toMatchObject({ kind: 'unreachable', status: undefined });
  });
});

it('writes nothing to the console', async () => {
  const written = (['log', 'info', 'warn', 'error', 'debug'] as const).map((level) =>
    vi.spyOn(console, level),
  );
  backendSends(problemAnswer({ body: { ...problem, detail: SECRET } }));

  await failure();

  for (const level of written) expect(level).not.toHaveBeenCalled();
});
