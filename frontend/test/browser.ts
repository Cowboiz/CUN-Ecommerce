import { http, HttpResponse } from 'msw';
import { FakeBackend, LostAnswer, REQUEST_ID } from './fakeBackend';
import { server } from './server';

/** jsdom has no Web Locks. This one follows the same rules within one page: first come first served, shared or alone. */
class Locks {
  private readonly queues = new Map<string, Queue>();

  request<T>(name: string, options: LockOptions, work: () => Promise<T>): Promise<T> {
    const queue = this.queues.get(name) ?? new Queue();
    this.queues.set(name, queue);
    return queue.request(options, work);
  }
}

class Queue {
  private held: LockMode[] = [];
  private waiting: { mode: LockMode; start: () => void }[] = [];

  async request<T>(
    { mode = 'exclusive', signal }: LockOptions,
    work: () => Promise<T>,
  ): Promise<T> {
    await new Promise<void>((resolve, reject) => {
      const entry = { mode, start: resolve };
      this.waiting.push(entry);
      signal?.addEventListener('abort', () => {
        if (!this.waiting.includes(entry)) return;
        this.waiting = this.waiting.filter((other) => other !== entry);
        reject(new DOMException('Waited too long', 'TimeoutError'));
        this.next();
      });
      this.next();
    });
    try {
      return await work();
    } finally {
      this.held.splice(this.held.indexOf(mode), 1);
      this.next();
    }
  }

  private next() {
    const [first] = this.waiting;
    if (!first) return;
    const free =
      first.mode === 'shared' ? !this.held.includes('exclusive') : this.held.length === 0;
    if (!free) return;
    this.waiting.shift();
    this.held.push(first.mode);
    first.start();
    this.next();
  }
}

export function setCsrfCookie(value: string | null) {
  document.cookie =
    value === null ? 'XSRF-TOKEN=; Max-Age=0; Path=/' : `XSRF-TOKEN=${value}; Path=/`;
}

/** Gives jsdom what a browser has, and lets a FakeBackend answer. JavaScript never sees the session cookie, as in reality. */
export function startBrowser(backend = new FakeBackend()) {
  Object.defineProperty(navigator, 'locks', { value: new Locks(), configurable: true });
  setCsrfCookie(null);
  const jar: { session: string | undefined } = { session: undefined };
  server.use(
    http.all('*/api/v1/*', async ({ request }) => {
      const text = await request.text();
      const answer = await backend
        .handle({
          method: request.method,
          path: new URL(request.url).pathname,
          session: jar.session,
          csrfCookie: /XSRF-TOKEN=([^;]*)/.exec(document.cookie)?.[1],
          csrfHeader: request.headers.get('X-XSRF-TOKEN') ?? undefined,
          body: text === '' ? undefined : JSON.parse(text),
        })
        .catch((error: unknown) => {
          if (error instanceof LostAnswer) return undefined;
          throw error;
        });
      if (!answer) return HttpResponse.error();
      if (answer.session !== undefined) jar.session = answer.session ?? undefined;
      if (answer.csrfCookie !== undefined) setCsrfCookie(answer.csrfCookie);
      const headers = {
        'X-Request-ID': REQUEST_ID,
        'Content-Type': 'application/json',
        ...answer.headers,
      };
      return new HttpResponse(answer.body === undefined ? null : JSON.stringify(answer.body), {
        status: answer.status,
        headers,
      });
    }),
  );
  return { backend, jar };
}
