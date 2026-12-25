const TIMEOUT_MS = 10_000;

// Formats of docs/API_CONTRACT.md. New business codes need no change here.
const ERROR_CODE = /^[A-Z][A-Z0-9_]{0,63}$/;
const REQUEST_ID = /^[A-Za-z0-9_-]{8,64}$/;

/**
 * - `unreachable`: no answer from the backend (network, timeout, or a proxy that could not reach it)
 * - `problem`: the backend refused or failed, in the error format of docs/API_CONTRACT.md
 * - `invalid`: an answer that does not follow the contract
 */
type ApiErrorKind = 'unreachable' | 'problem' | 'invalid';

interface ApiErrorDetails {
  status?: number | undefined;
  /** Stable code of the error format. Decide by this, never by text. */
  code?: string | undefined;
  requestId?: string | undefined;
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

  constructor(kind: ApiErrorKind, { status, code, requestId }: ApiErrorDetails = {}) {
    super(`API request failed: ${kind}`);
    this.name = 'ApiError';
    this.kind = kind;
    this.status = status;
    this.code = code;
    this.requestId = requestId;
  }
}

export interface ApiResponse<T> {
  data: T;
  requestId: string | undefined;
}

interface GetOptions<T> {
  /** Checks the body, together with the status if it matters. Returns it typed, or undefined if it is not as agreed. */
  parse: (body: unknown, status: number) => T | undefined;
  /** Statuses other than 2xx whose body is a normal answer. */
  alsoAccept?: readonly number[];
  signal?: AbortSignal;
}

/**
 * Reads JSON from the backend. The path is relative, so the browser sends the session cookie by itself
 * and no address is built into the application. Requests that change data come with the CSRF header in M2.
 */
export async function getJson<T>(
  path: `/api/${string}`,
  { parse, alsoAccept = [], signal }: GetOptions<T>,
): Promise<ApiResponse<T>> {
  const timeout = AbortSignal.timeout(TIMEOUT_MS);
  let response: Response;
  let text: string;
  try {
    response = await fetch(path, {
      headers: { Accept: 'application/json' },
      signal: signal ? AbortSignal.any([signal, timeout]) : timeout,
    });
    // Also fails here when the server cuts the connection in the middle of an answer.
    text = await response.text();
  } catch {
    throw new ApiError('unreachable');
  }

  const { status } = response;
  const mediaType = response.headers.get('Content-Type')?.split(';')[0]?.trim().toLowerCase();
  const sentId = response.headers.get('X-Request-ID');
  const requestId = sentId !== null && REQUEST_ID.test(sentId) ? sentId : undefined;

  if (mediaType === 'application/json' && (response.ok || alsoAccept.includes(status))) {
    const data = parse(parseJson(text), status);
    if (data !== undefined) return { data, requestId };
  }
  if (mediaType === 'application/problem+json') {
    const code = readProblemCode(parseJson(text), status, requestId);
    if (code !== undefined) throw new ApiError('problem', { status, code, requestId });
  }
  // The backend puts a request ID on every answer. A 5xx without one comes from the proxy in front of it.
  if (status >= 500 && sentId === null) {
    throw new ApiError('unreachable', { status });
  }
  throw new ApiError('invalid', { status, requestId });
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
  if (!valid) return undefined;
  return typeof body.code === 'string' && ERROR_CODE.test(body.code) ? body.code : undefined;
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
