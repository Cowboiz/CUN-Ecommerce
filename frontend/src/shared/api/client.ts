const TIMEOUT_MS = 10_000;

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

/** Never contains the response body, because error objects end up in logs and on screens. */
export class ApiError extends Error {
  readonly kind: ApiErrorKind;
  readonly status: number | undefined;
  readonly code: string | undefined;
  readonly requestId: string | undefined;

  constructor(kind: ApiErrorKind, { status, code, requestId }: ApiErrorDetails = {}) {
    super(`API request failed: ${code ?? kind}`);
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
  /** Checks the body and returns it typed, or undefined if it has another shape. */
  parse: (body: unknown) => T | undefined;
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
  const requestId = response.headers.get('X-Request-ID') ?? undefined;
  const body = parseJson(text);

  if (response.ok || alsoAccept.includes(status)) {
    const data = parse(body);
    if (data !== undefined) return { data, requestId };
  }
  if (isRecord(body) && typeof body.code === 'string') {
    throw new ApiError('problem', { status, code: body.code, requestId });
  }
  // The backend puts a request ID on every answer. A 5xx without one comes from the proxy in front of it.
  if (status >= 500 && requestId === undefined) {
    throw new ApiError('unreachable', { status });
  }
  throw new ApiError('invalid', { status, requestId });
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
