import { readFileSync } from 'node:fs';
import { createServer, type IncomingMessage } from 'node:http';
import type { AddressInfo } from 'node:net';
import { extname, resolve, sep } from 'node:path';
import { test as base, type Page } from '@playwright/test';
import { FakeBackend, LostAnswer } from '../test/fakeBackend';

const DIST = resolve(import.meta.dirname, '../dist');
const NGINX = resolve(import.meta.dirname, '../../infrastructure/nginx/nginx.conf');

const types: Record<string, string> = {
  '.html': 'text/html',
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.woff2': 'font/woff2',
};

/** The policy that is really delivered, so that a page that needs more is noticed here. */
export function policyOfNginx(): string {
  const policy = /"(default-src [^"]+)"/.exec(readFileSync(NGINX, 'utf8'))?.[1];
  if (policy === undefined) throw new Error('nginx.conf has no Content-Security-Policy');
  return policy;
}

/** Serves the built application as nginx does, with a model as the backend. */
export async function startSite(backend = new FakeBackend()) {
  const policy = policyOfNginx();
  const server = createServer((request, response) => {
    const path = new URL(request.url ?? '/', 'http://localhost').pathname;
    if (path.startsWith('/api/')) {
      answerApi(request, path).then(
        ({ status, headers, body }) => response.writeHead(status, headers).end(body),
        (error: unknown) => {
          if (!(error instanceof LostAnswer)) console.error(error);
          response.destroy();
        },
      );
      return;
    }
    const file = resolve(DIST, `.${path}`);
    const isFile = extname(path) !== '' && file.startsWith(DIST + sep);
    let content: Buffer;
    try {
      content = readFileSync(isFile ? file : `${DIST}/index.html`);
    } catch {
      response.writeHead(path === '/favicon.ico' ? 204 : 404).end();
      return;
    }
    response
      .writeHead(200, {
        'Content-Type': types[isFile ? extname(path) : '.html'] ?? 'application/octet-stream',
        'Content-Security-Policy': policy,
        'X-Content-Type-Options': 'nosniff',
      })
      .end(content);
  });

  async function answerApi(request: IncomingMessage, path: string) {
    let text = '';
    for await (const part of request) text += String(part);
    const cookies = new Map(
      (request.headers.cookie ?? '')
        .split('; ')
        .map((cookie) => cookie.split('=') as [string, string]),
    );
    const header = request.headers['x-xsrf-token'];
    const answer = await backend.handle({
      method: request.method ?? '',
      path,
      session: cookies.get('SESSION'),
      csrfCookie: cookies.get('XSRF-TOKEN'),
      csrfHeader: typeof header === 'string' ? header : undefined,
      body: text === '' ? undefined : JSON.parse(text),
    });
    const set = (name: string, value: string | null | undefined, more: string) =>
      value === undefined
        ? []
        : [
            `${name}=${value ?? ''}; Path=/; SameSite=Lax${more}${value === null ? '; Max-Age=0' : ''}`,
          ];
    return {
      status: answer.status,
      headers: {
        'Content-Type': 'application/json',
        'X-Request-ID': 'test-request-1',
        'Cache-Control': 'no-store',
        ...answer.headers,
        'Set-Cookie': [
          ...set('SESSION', answer.session, '; HttpOnly'),
          ...set('XSRF-TOKEN', answer.csrfCookie, ''),
        ],
      },
      body: answer.body === undefined ? '' : JSON.stringify(answer.body),
    };
  }

  await new Promise<void>((done) => server.listen(0, '127.0.0.1', done));
  return {
    backend,
    // The name, because browsers count it as a secure context.
    url: `http://localhost:${(server.address() as AddressInfo).port.toString()}`,
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}

type Site = Awaited<ReturnType<typeof startSite>>;

/** Tells what a page has done against the rules: blocked by the policy, failed scripts, requests to other hosts. */
export function watch(page: Page, origin: string): string[] {
  const complaints: string[] = [];
  page.on('pageerror', (error) => complaints.push(`script: ${error.message}`));
  page.on('console', (message) => {
    // The browser also writes a line for each answer such as 401, which is part of normal work.
    if (message.type() === 'error' && !message.text().startsWith('Failed to load resource')) {
      complaints.push(`console: ${message.text()}`);
    }
  });
  page.on('request', (request) => {
    if (!request.url().startsWith(`${origin}/`)) complaints.push(`foreign: ${request.url()}`);
  });
  return complaints;
}

export const test = base.extend<{ site: Site; openTab: (path: string) => Promise<Page> }>({
  site: async ({}, use) => {
    const site = await startSite();
    await use(site);
    site.close();
    test.expect(site.backend.overlaps, 'requests about the session at the same time').toEqual([]);
  },
  /** All tabs of a test belong to the same browser window: common cookies, locks and messages. */
  openTab: async ({ site, context }, use) => {
    const complaints: string[][] = [];
    await use(async (path) => {
      const page = await context.newPage();
      complaints.push(watch(page, site.url));
      await page.goto(site.url + path);
      return page;
    });
    test.expect(complaints.flat(), 'complaints of the browser').toEqual([]);
  },
});

export const { expect } = test;

/** The page of the profile, for this account. */
export async function showsProfile(page: Page, email: string) {
  await expect(page.getByRole('heading', { level: 1, name: 'Hồ sơ' })).toBeVisible();
  await expect(page.getByLabel('Email')).toHaveValue(email);
}

export async function logOut(page: Page) {
  await page.getByRole('button', { name: /^Tài khoản: / }).click();
  await page.getByRole('button', { name: 'Đăng xuất' }).click();
}

export async function logIn(page: Page, email: string, password: string) {
  await page.getByLabel('Email').fill(email);
  await page.getByLabel('Mật khẩu', { exact: true }).fill(password);
  await page.getByRole('button', { name: 'Đăng nhập' }).click();
}
