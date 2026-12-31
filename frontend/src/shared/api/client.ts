const TIMEOUT_MS = 10_000;

// Formats of docs/API_CONTRACT.md.
const ERROR_CODE = /^[A-Z][A-Z0-9_]{0,63}$/;
/**
 * The codes by which this application decides something, each with its only status. With another one the answer breaks the
 * contract and counts for nothing: a 500 that says CSRF_TOKEN_INVALID does not prove that the change was not made.
 */
const STATUS_OF = {
  VALIDATION_FAILED: 400,
  CURRENT_PASSWORD_WRONG: 400,
  RESET_LINK_INVALID: 400,
  UNAUTHENTICATED: 401,
  INVALID_CREDENTIALS: 401,
  CSRF_TOKEN_INVALID: 403,
  ACCOUNT_LOCKED: 403,
  NOT_FOUND: 404,
  EMAIL_TAKEN: 409,
  ADDRESS_LIMIT_REACHED: 409,
  RATE_LIMITED: 429,
} as const;
const STATUSES = new Map<string, number>(Object.entries(STATUS_OF));
const REQUEST_ID = /^[A-Za-z0-9_-]{8,64}$/;
const FIELD = /^[A-Za-z][A-Za-z0-9.[\]]{0,63}$/;
const SECONDS = /^[0-9]{1,6}$/;

/**
 * - `unreachable`: no answer from the backend (network, timeout, or a proxy that could not reach it)
 * - `problem`: the backend refused or failed, in the error format of docs/API_CONTRACT.md
 * - `invalid`: an answer that does not follow the contract
 */
type ApiErrorKind = 'unreachable' | 'problem' | 'invalid';

interface ApiErrorDetails {
  status?: number | undefined;
  /** Stable code of the error format. Decide by this with hasCode(), never by text. */
  code?: string | undefined;
  requestId?: string | undefined;
  /** Names of the fields that the backend refused. Its texts about them are left out. */
  fields?: readonly string[] | undefined;
  /** Seconds to wait, only together with status 429. */
  retryAfter?: number | undefined;
}

/**
 * Holds only checked values, never the body or a text of the server, because error objects end up in logs and on
 * screens. The message is fixed for the same reason: even a well-formed code is chosen by the other side.
 */
export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number | undefined;
  readonly code: string | undefined;
  readonly requestId: string | undefined;
  readonly fields: readonly string[] | undefined;
  readonly retryAfter: number | undefined;

  constructor(
    kind: ApiErrorKind,
    { status, code, requestId, fields, retryAfter }: ApiErrorDetails = {},
  ) {
    super(`API request failed: ${kind}`);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = status;
    this.code = code;
    this.requestId = requestId;
    this.fields = fields;
    this.retryAfter = retryAfter;
  }
}

/** The way to decide by a code. It accepts only codes whose status was checked. */
export function hasCode(error: unknown, code: keyof typeof STATUS_OF): error is ApiError {
  return error instanceof ApiError && error.code === code;
}

/** The server has said no, so nothing has changed. After an error of its own (5xx) that is not certain. */
export function isRefusal(error: unknown): boolean {
  return error instanceof ApiError && error.kind === 'problem' && (error.status ?? 500) < 500;
}

/** After a change: nobody knows whether it took effect. */
export function isUnclear(error: unknown): boolean {
  return error instanceof ApiError && !isRefusal(error);
}

export interface ApiResponse<T> {
  data: T;
  requestId: string | undefined;
}

type ApiPath = `/api/${string}`;

interface GetOptions<T> {
  /** Checks the body, together with the status if it matters. Returns it typed, or undefined if it is not as agreed. */
  parse: (body: unknown, status: number) => T | undefined;
  /** Statuses other than 2xx whose body is a normal answer. */
  alsoAccept?: readonly number[];
  signal?: AbortSignal;
}

interface SendOptions<T> {
  /** Value of the cookie XSRF-TOKEN. Only src/shared/session gives it, so no request leaves without its checks. */
  csrfToken: string;
  body?: unknown;
  /** Without it the answer must be empty, as for 202 and 204. */
  parse?: (body: unknown) => T | undefined;
}

/**
 * Reads JSON from the backend. The path is relative, so the browser sends the session cookie by itself
 * and no address is built into the application.
 */
export async function getJson<T>(
  path: ApiPath,
  { parse, alsoAccept = [], signal }: GetOptions<T>,
): Promise<ApiResponse<T>> {
  const answer = await exchange(path, {}, signal);
  if (answer.isJson && (answer.ok || alsoAccept.includes(answer.status))) {
    const data = parse(parseJson(answer.text), answer.status);
    if (data !== undefined) return { data, requestId: answer.requestId };
  }
  throw errorOf(answer);
}

/**
 * Sends a change. It is never repeated here: after a failure without an answer nobody knows whether it took effect.
 * `expected` is the one status that the contract names for success.
 */
export async function sendJson<T = undefined>(
  method: 'POST' | 'PUT' | 'PATCH' | 'DELETE',
  path: ApiPath,
  expected: number,
  { csrfToken, body, parse }: SendOptions<T>,
): Promise<T> {
  const answer = await exchange(path, {
    method,
    headers: {
      'X-XSRF-TOKEN': csrfToken,
      ...(body === undefined ? {} : { 'Content-Type': 'application/json' }),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  if (answer.status === expected) {
    if (parse === undefined) {
      // The type parameter is only free together with "parse".
      if (answer.text === '') return undefined as T;
    } else if (answer.isJson) {
      const data = parse(parseJson(answer.text));
      if (data !== undefined) return data;
    }
  }
  throw errorOf(answer);
}

interface Answer {
  ok: boolean;
  status: number;
  text: string;
  isJson: boolean;
  isProblem: boolean;
  /** As sent. A malformed one counts as sent, but is not used. */
  sentId: string | null;
  requestId: string | undefined;
  retryAfter: string | null;
}

async function exchange(
  path: ApiPath,
  init: Omit<RequestInit, 'headers'> & { headers?: Record<string, string> },
  signal?: AbortSignal,
): Promise<Answer> {
  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  let response: Response;
  let text: string;
  try {
    response = await fetch(path, {
      ...init,
      headers: { Accept: 'application/json', ...init.headers },
      signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    });
    // Also fails here when the server cuts the connection in the middle of an answer.
    text = await response.text();
  } catch {
    throw new ApiError('unreachable');
  }
  const mediaType = response.headers.get('Content-Type')?.split(';')[0]?.trim().toLowerCase();
  const sentId = response.headers.get('X-Request-ID');
  return {
    ok: response.ok,
    status: response.status,
    text,
    isJson: mediaType === 'application/json',
    isProblem: mediaType === 'application/problem+json',
    sentId,
    requestId: sentId !== null && REQUEST_ID.test(sentId) ? sentId : undefined,
    retryAfter: response.headers.get('Retry-After'),
  };
}

function errorOf({ status, text, isProblem, sentId, requestId, retryAfter }: Answer): ApiError {
  if (isProblem) {
    const body = parseJson(text);
    const code = readProblemCode(body, status, requestId);
    if (code !== undefined) {
      return new ApiError('problem', {
        status,
        code,
        requestId,
        fields: code === 'VALIDATION_FAILED' ? readFields(body) : undefined,
        // The other form, a date, is not part of the contract.
        retryAfter:
          status === 429 && retryAfter !== null && SECONDS.test(retryAfter)
            ? Number(retryAfter)
            : undefined,
      });
    }
  }
  // The backend puts a request ID on every answer. A 5xx without one comes from the proxy in front of it.
  if (status >= 500 && sentId === null) return new ApiError('unreachable', { status });
  return new ApiError('invalid', { status, requestId });
}

function readFields(body: unknown): string[] {
  if (!isRecord(body) || !Array.isArray(body.errors)) return [];
  return body.errors.flatMap((entry: unknown) =>
    isRecord(entry) && typeof entry.field === 'string' && FIELD.test(entry.field)
      ? [entry.field]
      : [],
  );
}

/** Returns the code if the body is a complete error of the contract and agrees with the status and the header. */
function readProblemCode(
  body: unknown,
  status: number,
  requestId: string | undefined,
): string | undefined {
  const valid =
    isRecord(body) &&
    status >= 400 &&
    body.status === status &&
    requestId !== undefined &&
    body.requestId === requestId &&
    typeof body.type === 'string' &&
    typeof body.title === 'string' &&
    typeof body.instance === 'string' &&
    // Absent for a status without its own code.
    (body.detail === undefined || body.detail === null || typeof body.detail === 'string');
  if (!valid || typeof body.code !== 'string' || !ERROR_CODE.test(body.code)) return undefined;
  // A code that is not in the list is only shown as "unexpected", so its status decides nothing.
  return (STATUSES.get(body.code) ?? status) === status ? body.code : undefined;
}

function parseJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return undefined;
  }
}

export function isRecord(value: unknown): value is Record<string, unknown> {
  return typeof value === 'object' && value !== null;
}
