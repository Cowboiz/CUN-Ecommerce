import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import type { Page } from '@playwright/test';
import { gate, NEW_PASSWORD, PASSWORD, problem, RESET_TOKEN } from '../test/fakeBackend';
import { expect, logIn, test } from './site';

const EMAIL = 'an@example.test';
const API = '/api/v1/auth';
// Only here. ESLint and the size of the bundle keep it out of the application.
const axe = readFileSync(createRequire(import.meta.url).resolve('axe-core/axe.min.js'), 'utf8');

async function expectAccessible(page: Page) {
  // Through the debugger of the browser, because the page itself may not run foreign scripts.
  const violations = await page.evaluate(`${axe};
    axe.run(document, { runOnly: ['wcag2a', 'wcag2aa', 'wcag21a', 'wcag21aa', 'wcag22aa', 'best-practice'] })
      .then((result) => result.violations.map((rule) => rule.id + ': ' + rule.nodes.map((node) => node.target.join(' ')).join(', ')))`);
  expect(violations).toEqual([]);
}

/** To look at them: CUN_PICTURES=<folder> npm run test:browser */
async function picture(page: Page, name: string) {
  const folder = process.env.CUN_PICTURES;
  if (folder) await page.screenshot({ path: `${folder}/${name}.png`, fullPage: true });
}

const password = (page: Page) => page.getByLabel(/^Mật khẩu( mới)?$/);

/** Each state that a user can meet, from a fresh start. */
const states: Record<
  string,
  { path: string; before?: string; reach?: (page: Page) => Promise<unknown> }
> = {
  login: { path: '/login' },
  'login-empty': {
    path: '/login',
    reach: async (page) => {
      await page.getByRole('button', { name: 'Đăng nhập' }).click();
      await expect(page.getByText('Hãy nhập email.')).toBeVisible();
    },
  },
  'login-refused': {
    path: '/login',
    reach: async (page) => {
      await logIn(page, EMAIL, 'wrong password here');
      await expect(page.getByRole('alert')).toBeVisible();
    },
  },
  'login-limited': {
    path: '/login',
    before: 'RATE_LIMITED',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByRole('alert')).toContainText('13 phút');
    },
  },
  register: { path: '/register' },
  'register-errors': {
    path: '/register',
    reach: async (page) => {
      await page.getByLabel('Tên hiển thị').fill('Chi');
      await page.getByLabel('Email').fill(EMAIL);
      await password(page).fill(PASSWORD);
      await page.getByRole('button', { name: 'Tạo tài khoản' }).click();
      await expect(page.getByText('Email này đã có tài khoản.')).toBeVisible();
      await password(page).fill('ngắn');
      await page.keyboard.press('Tab');
      await expect(page.getByText('Cần thêm 11 ký tự.')).toBeVisible();
    },
  },
  forgot: { path: '/forgot-password' },
  'forgot-sent': {
    path: '/forgot-password',
    reach: async (page) => {
      await page.getByLabel('Email').fill(`${'a-very-long-name-'.repeat(3)}@example.test`);
      await page.keyboard.press('Enter');
      await expect(page.getByRole('status')).toBeVisible();
    },
  },
  reset: { path: `/reset-password#token=${RESET_TOKEN}` },
  'reset-invalid': { path: '/reset-password' },
  'reset-done': {
    path: `/reset-password#token=${RESET_TOKEN}`,
    reach: async (page) => {
      await password(page).fill(NEW_PASSWORD);
      await page.keyboard.press('Enter');
      await expect(page.getByText('Đã đổi mật khẩu')).toBeVisible();
    },
  },
  account: {
    path: '/login',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByRole('heading', { name: 'Tài khoản' })).toBeVisible();
    },
  },
};

for (const [name, { path, before, reach }] of Object.entries(states)) {
  test(`${name}: accessible, and fits every width`, async ({ site, openTab }) => {
    if (before) {
      const answer = problem(429, before);
      site.backend.beforeNext(`${API}/login`, () => ({
        ...answer,
        headers: { ...answer.headers, 'Retry-After': '750' },
      }));
    }
    const page = await openTab(path);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await reach?.(page);
    await page.evaluate(() => document.fonts.ready.then(() => undefined));

    // 640 pixels with 200 % zoom are 320, the narrowest width that WCAG asks for.
    for (const width of [1280, 768, 360, 320]) {
      await page.setViewportSize({ width, height: 800 });
      const wide = await page.evaluate(() => document.documentElement.scrollWidth);
      expect(wide, `width of the page at ${width.toString()}`).toBeLessThanOrEqual(width);
      await expectAccessible(page);
      if (width !== 320) await picture(page, `${name}-${width.toString()}`);
    }
    const small = await page
      .locator('main :is(button, input)')
      .evaluateAll((elements) =>
        elements
          .map((element) => element.getBoundingClientRect())
          .filter(({ width, height }) => Math.round(width) < 44 || Math.round(height) < 44),
      );
    expect(small, 'targets under 44 pixels').toEqual([]);
  });
}

test('waiting is visible and is no reason to send twice', async ({ site, openTab }) => {
  const slow = gate();
  site.backend.afterNext(`${API}/login`, slow.step);
  const page = await openTab('/login');
  await logIn(page, EMAIL, PASSWORD);
  await slow.arrived;

  const busy = page.getByRole('button', { name: 'Đang đăng nhập…' });
  await expect(busy).toHaveAttribute('aria-disabled', 'true');
  await expectAccessible(page);
  await picture(page, 'login-busy-360');
  await busy.click({ force: true });
  slow.open();

  await expect(page.getByRole('heading', { name: 'Tài khoản' })).toBeVisible();
  expect(site.backend.log.filter((line) => line.startsWith('POST'))).toHaveLength(1);
});

test('everything works with the keyboard alone, with a visible focus', async ({ openTab }) => {
  const page = await openTab('/login');
  await expect(page.getByLabel('Email')).toBeVisible();
  const focused = () =>
    page.evaluate(() => {
      const element = document.activeElement as HTMLElement;
      const { outlineStyle, outlineWidth } = getComputedStyle(element);
      return {
        name:
          element.getAttribute('aria-label') ??
          (element as HTMLInputElement).labels?.[0]?.textContent ??
          element.textContent,
        visible: outlineStyle !== 'none' && parseFloat(outlineWidth) >= 2,
      };
    });

  const order: string[] = [];
  for (let i = 0; i < 12 && order.at(-1) !== 'Đăng ký'; i++) {
    await page.keyboard.press('Tab');
    const { name, visible } = await focused();
    expect(visible, `focus of "${name}"`).toBe(true);
    order.push(name);
  }
  expect(order.slice(-6)).toEqual([
    'Email',
    'Mật khẩu',
    'Hiện mật khẩu',
    'Quên mật khẩu?',
    'Đăng nhập',
    'Đăng ký',
  ]);

  // Leads to the next page, whose heading is announced.
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Tạo tài khoản' })).toBeFocused();
  await page.goBack();
  await page.getByLabel('Email').focus();
  await page.keyboard.type(EMAIL);
  await page.keyboard.press('Tab');
  await page.keyboard.type(PASSWORD);
  await page.keyboard.press('Enter');
  await expect(page.getByRole('heading', { name: 'Tài khoản' })).toBeFocused();
});

test('a reset link leaves no trace, and does not come back', async ({ openTab, context }) => {
  const page = await openTab(`/reset-password#token=${RESET_TOKEN}`);
  await expect(page.getByRole('heading', { name: 'Đặt mật khẩu mới' })).toBeVisible();

  const traces = () =>
    page.evaluate(() =>
      [
        location.href,
        JSON.stringify(history.state),
        document.documentElement.outerHTML,
        JSON.stringify([Object.entries(localStorage), Object.entries(sessionStorage)]),
      ].join('\n'),
    );
  expect(await traces()).not.toContain(RESET_TOKEN);
  expect(JSON.stringify(await context.storageState())).not.toContain(RESET_TOKEN);

  await page.reload();
  await expect(page.getByRole('heading', { name: 'Liên kết không còn dùng được' })).toBeVisible();
  // A second link in the same tab only changes the fragment, so the page is not loaded again.
  await page.evaluate((token) => (location.hash = `token=${token}`), RESET_TOKEN);
  await expect(page.getByRole('heading', { name: 'Đặt mật khẩu mới' })).toBeVisible();
  expect(await traces()).not.toContain(RESET_TOKEN);
  await page.goBack();
  expect(await traces()).not.toContain(RESET_TOKEN);
});

test('nothing personal stays in the storage of the browser', async ({ openTab }) => {
  const page = await openTab('/login');
  await logIn(page, EMAIL, PASSWORD);
  await expect(page.getByRole('heading', { name: 'Tài khoản' })).toBeVisible();

  const stored = await page.evaluate(async () => ({
    storage: [Object.entries(localStorage), Object.entries(sessionStorage)],
    databases: await indexedDB.databases(),
    caches: await caches.keys(),
    cookies: document.cookie.split('; ').map((cookie) => cookie.split('=')[0]),
    history: JSON.stringify(history.state),
  }));
  expect(stored).toMatchObject({
    storage: [[], []],
    databases: [],
    caches: [],
    cookies: ['XSRF-TOKEN'],
  });
  expect(stored.history).not.toContain(EMAIL);
});

test('the policy stops scripts and styles that somebody writes into a page', async ({
  site,
  context,
}) => {
  const page = await context.newPage();
  await page.goto(`${site.url}/login`);
  await expect(page.getByRole('heading', { level: 1 })).toBeVisible();

  const blocked = await page.evaluate(async () => {
    const found: string[] = [];
    document.addEventListener('securitypolicyviolation', (event) =>
      found.push(event.effectiveDirective),
    );
    const script = document.createElement('script');
    script.textContent = 'window.attacked = true';
    document.body.append(script);
    document.body.insertAdjacentHTML(
      'beforeend',
      '<p style="color:red">x</p><img src="https://evil.invalid/x.png">',
    );
    await fetch('https://evil.invalid/').catch(() => undefined);
    await new Promise((done) => setTimeout(done, 300));
    return { found: [...new Set(found)].sort(), attacked: 'attacked' in window };
  });
  expect(blocked).toEqual({
    found: ['connect-src', 'img-src', 'script-src-elem', 'style-src-attr'],
    attacked: false,
  });
});

test('animations stop for people who ask for that', async ({ site, openTab }) => {
  const slow = gate();
  site.backend.afterNext(`${API}/login`, slow.step);
  const page = await openTab('/login');
  await page.emulateMedia({ reducedMotion: 'reduce' });
  await logIn(page, EMAIL, PASSWORD);
  await slow.arrived;

  const moving = await page.evaluate(
    () =>
      document
        .getAnimations()
        .filter((animation) => Number(animation.effect?.getComputedTiming().duration) > 1).length,
  );
  expect(moving).toBe(0);
  slow.open();
});
