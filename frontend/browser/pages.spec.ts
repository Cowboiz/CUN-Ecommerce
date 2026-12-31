import { readFileSync } from 'node:fs';
import { createRequire } from 'node:module';
import type { Page } from '@playwright/test';
import {
  gate,
  NEW_PASSWORD,
  OTHER_RESET_TOKEN,
  PASSWORD,
  problem,
  RESET_TOKEN,
  type FakeBackend,
} from '../test/fakeBackend';
import { expect, logIn, test } from './site';

const ADDRESSES = '/api/v1/me/addresses';
const LIST = '/account/addresses';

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
  {
    path: string;
    before?: string;
    /** How many the account has. */
    addresses?: number;
    /** The next request to this path is answered with 500. */
    fails?: string;
    reach?: (page: Page, backend: FakeBackend) => Promise<unknown>;
  }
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
  profile: {
    path: '/login',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByRole('heading', { name: 'Hồ sơ' })).toBeVisible();
    },
  },
  'profile-menu': {
    path: '/login?next=/account/profile',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByRole('button', { name: 'Tài khoản: An' }).click();
      await expect(page.getByRole('button', { name: 'Đăng xuất' })).toBeVisible();
    },
  },
  'profile-wrong-password': {
    path: '/login?next=/account/profile',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByLabel('Mật khẩu hiện tại').fill('not my password');
      await page.getByLabel('Mật khẩu mới').fill(NEW_PASSWORD);
      await page.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await expect(page.getByText('Mật khẩu hiện tại không đúng.')).toBeVisible();
    },
  },
  'profile-password-changed': {
    path: '/login?next=/account/profile',
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByLabel('Mật khẩu hiện tại').fill(PASSWORD);
      await page.getByLabel('Mật khẩu mới').fill(NEW_PASSWORD);
      await page.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await expect(page.getByText('Đã đổi mật khẩu')).toBeVisible();
    },
  },
  'profile-password-unclear': {
    path: '/login?next=/account/profile',
    reach: async (page, backend) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByLabel('Mật khẩu hiện tại').fill(PASSWORD);
      await page.getByLabel('Mật khẩu mới').fill(NEW_PASSWORD);
      backend.beforeNext('/api/v1/me/password', () => problem(500, 'INTERNAL_ERROR'));
      await page.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await expect(page.getByText(/Đừng gửi lại ngay/)).toBeVisible();
    },
  },
  'profile-name-outdated': {
    path: '/login?next=/account/profile',
    reach: async (page, backend) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByLabel('Tên hiển thị').fill('An Nhiên');
      backend.beforeNext('/api/v1/auth/me', () => problem(500, 'INTERNAL_ERROR'));
      await page.getByRole('button', { name: 'Lưu' }).click();
      await expect(page.getByText(/vẫn hiện tên cũ/)).toBeVisible();
    },
  },
  addresses: {
    path: `/login?next=${LIST}`,
    addresses: 2,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByText('Mặc định', { exact: true })).toBeVisible();
    },
  },
  'addresses-empty': {
    path: `/login?next=${LIST}`,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByText('Chưa có địa chỉ nào')).toBeVisible();
    },
  },
  'addresses-full': {
    path: `/login?next=${LIST}`,
    addresses: 20,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByText('Bạn đã có 20 địa chỉ')).toBeVisible();
    },
  },
  'addresses-not-loaded': {
    path: `/login?next=${LIST}`,
    fails: ADDRESSES,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await expect(page.getByText('Không tải được địa chỉ')).toBeVisible();
    },
  },
  'address-delete': {
    path: `/login?next=${LIST}`,
    addresses: 2,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await page
        .getByRole('button', { name: /^Xoá địa chỉ của/ })
        .first()
        .click();
      await expect(page.getByRole('dialog')).toBeVisible();
    },
  },
  'address-form-errors': {
    path: `/login?next=${LIST}/new`,
    addresses: 1,
    reach: async (page) => {
      await logIn(page, EMAIL, PASSWORD);
      await page.getByLabel('Người nhận').fill('Nguyễn Văn An');
      await page.getByLabel('Số điện thoại').fill('09012');
      await page.getByRole('button', { name: 'Lưu địa chỉ' }).click();
      await expect(page.getByText(/Hãy nhập số di động 10 chữ số/)).toBeVisible();
    },
  },
};

for (const [name, { path, before, addresses = 0, fails, reach }] of Object.entries(states)) {
  test(`${name}: accessible, and fits every width`, async ({ site, openTab }) => {
    if (before) {
      const answer = problem(429, before);
      site.backend.beforeNext(`${API}/login`, () => ({
        ...answer,
        headers: { ...answer.headers, 'Retry-After': '750' },
      }));
    }
    for (let i = 0; i < addresses; i++) {
      // One word that is longer than a phone is wide.
      site.backend.addAddress(EMAIL, { street: i === 0 ? 'Số 12, đường Ví Dụ' : 'x'.repeat(90) });
    }
    if (fails) site.backend.beforeNext(fails, () => problem(500, 'INTERNAL_ERROR'));
    const page = await openTab(path);
    await expect(page.getByRole('heading', { level: 1 })).toBeVisible();
    await reach?.(page, site.backend);
    await page.evaluate(() => document.fonts.ready.then(() => undefined));

    // 640 pixels with 200 % zoom are 320, the narrowest width that WCAG asks for.
    for (const width of [1280, 1024, 768, 360, 320]) {
      await page.setViewportSize({ width, height: 800 });
      const wide = await page.evaluate(() => document.documentElement.scrollWidth);
      expect(wide, `width of the page at ${width.toString()}`).toBeLessThanOrEqual(width);
      await expectAccessible(page);
      if (width !== 320) await picture(page, `${name}-${width.toString()}`);
    }
    const small = await page
      // Hidden ones are for password managers. The target of a checkbox is its label.
      .locator('main :is(button, input:not([hidden])), nav a, li a')
      .evaluateAll((elements) =>
        elements
          .filter((element) => element.checkVisibility())
          .map((element) =>
            (element.matches('[type=checkbox]')
              ? (element.closest('label') ?? element)
              : element
            ).getBoundingClientRect(),
          )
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

  await expect(page.getByRole('heading', { name: 'Hồ sơ' })).toBeVisible();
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
  await expect(page.getByRole('heading', { name: 'Hồ sơ' })).toBeFocused();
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

const RESETS = '/api/v1/auth/password-resets';

for (const [result, answer] of [
  ['succeeds', undefined],
  ['is refused', problem(400, 'RESET_LINK_INVALID')],
] as const) {
  test(`a second reset link in the same tab stays when the first one ${result} late`, async ({
    site,
    openTab,
  }) => {
    const page = await openTab(`/reset-password#token=${RESET_TOKEN}`);
    const slow = gate();
    site.backend.beforeNext(RESETS, async () => {
      await slow.step();
      return answer;
    });
    const field = page.getByLabel('Mật khẩu mới', { exact: true });
    await field.fill(NEW_PASSWORD);
    await page.getByRole('button', { name: 'Đặt mật khẩu' }).click();
    await slow.arrived;

    await page.evaluate((token) => (location.hash = `token=${token}`), OTHER_RESET_TOKEN);
    await expect(field).toHaveValue('');
    await field.fill('typed for the second');
    // Every change of the session ends with this request, a refusal does not.
    const late = page.waitForResponse((response) => response.url().endsWith(RESETS));
    slow.open();
    await late;
    // The lock is free only after everything that belongs to the first link.
    await page.evaluate(() => navigator.locks.request('cun-session', () => undefined));
    await page.evaluate(() => new Promise((done) => setTimeout(done, 100)));

    await expect(field).toHaveValue('typed for the second');
    await field.fill('a third horse battery');
    await page.getByRole('button', { name: 'Đặt mật khẩu' }).click();
    await expect(page.getByRole('status')).toContainText('Đã đổi mật khẩu');
    expect(site.backend.accounts.get(EMAIL)?.password).toBe('a third horse battery');

    // Used: neither the history nor a reload brings a form with a token back.
    await page.goBack();
    await expect(page.getByRole('heading', { name: 'Đặt mật khẩu mới' })).toBeHidden();
    await page.reload();
    await expect(page.getByRole('heading', { name: 'Đặt mật khẩu mới' })).toBeHidden();
  });
}

test('a reset that ends after its page was left does not lead away, and its link does not come back', async ({
  site,
  openTab,
}) => {
  const page = await openTab('/forgot-password');
  await page.evaluate((token) => {
    location.href = `/reset-password#token=${token}`;
  }, RESET_TOKEN);
  await expect(page.getByRole('heading', { name: 'Đặt mật khẩu mới' })).toBeVisible();
  const slow = gate();
  site.backend.afterNext(RESETS, slow.step);
  await page.getByLabel('Mật khẩu mới', { exact: true }).fill(NEW_PASSWORD);
  await page.getByRole('button', { name: 'Đặt mật khẩu' }).click();
  await slow.arrived;

  await page.getByRole('link', { name: 'CUN, trang chủ' }).click();
  const shown = page.getByRole('heading', { level: 1 });
  await expect(shown).not.toHaveText('Đặt mật khẩu mới');
  const title = (await shown.textContent()) ?? '';
  slow.open();
  await page.evaluate(() => navigator.locks.request('cun-session', () => undefined));
  await page.evaluate(() => new Promise((done) => setTimeout(done, 100)));
  await expect(shown).toHaveText(title);

  await page.goBack();
  await expect(page.getByRole('heading', { name: 'Liên kết không còn dùng được' })).toBeVisible();
});

test('nothing personal stays in the storage of the browser', async ({ openTab }) => {
  const page = await openTab('/login');
  await logIn(page, EMAIL, PASSWORD);
  await expect(page.getByRole('heading', { name: 'Hồ sơ' })).toBeVisible();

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

test('the question before a deletion keeps the keyboard inside and gives the focus back', async ({
  site,
  openTab,
}) => {
  site.backend.addAddress(EMAIL);
  const page = await openTab(`/login?next=${LIST}`);
  await logIn(page, EMAIL, PASSWORD);
  const remove = page.getByRole('button', { name: /^Xoá địa chỉ của/ });
  await remove.focus();
  await page.keyboard.press('Enter');

  const keep = page.getByRole('button', { name: 'Giữ lại' });
  const confirm = page.getByRole('button', { name: 'Xoá địa chỉ', exact: true });
  await expect(keep).toBeFocused();
  await page.keyboard.press('Tab');
  await expect(confirm).toBeFocused();
  for (let i = 0; i < 4; i++) {
    await page.keyboard.press('Tab');
    // The browser itself may take its turn, but nothing behind the dialog.
    const behind = await page.evaluate(
      () => document.activeElement !== document.body && !document.activeElement?.closest('dialog'),
    );
    expect(behind).toBe(false);
  }
  await page.keyboard.press('Escape');
  await expect(page.getByRole('dialog')).toBeHidden();
  await expect(remove).toBeFocused();
  expect(site.backend.log.filter((line) => line.startsWith('DELETE'))).toEqual([]);

  const slow = gate();
  const { id } = site.backend.addressesOf(EMAIL)[0] ?? { id: '' };
  site.backend.beforeNext(`${ADDRESSES}/${id}`, async () => {
    await slow.step();
    return undefined;
  });
  await remove.click();
  await confirm.dblclick();
  await slow.arrived;
  await page.keyboard.press('Escape');
  await expect(page.getByRole('dialog')).toBeVisible();
  slow.open();
  await expect(page.getByText('Chưa có địa chỉ nào')).toBeVisible();
  await expect(page.getByRole('heading', { level: 1 })).toBeFocused();
  expect(site.backend.log.filter((line) => line.startsWith('DELETE'))).toHaveLength(1);
});

test('nothing of the account pages stays in the browser, also of a form that was not sent', async ({
  site,
  openTab,
}) => {
  const said: string[] = [];
  const page = await openTab(`/login?next=${LIST}/new`);
  await page.exposeFunction('note', (text: string) => {
    said.push(text);
  });
  await page.evaluate(() => {
    new BroadcastChannel('cun-session').onmessage = ({ data }) => {
      (window as unknown as { note: (text: string) => void }).note(JSON.stringify(data));
    };
  });
  await logIn(page, EMAIL, PASSWORD);
  await page.getByLabel('Người nhận').fill('Private person');
  await page.getByLabel('Số điện thoại').fill('0912345678');
  await page.getByLabel('Tỉnh / Thành phố').fill('Private province');
  await page.getByLabel('Xã / Phường / Đặc khu').fill('Private ward');
  await page.getByLabel('Số nhà, đường, thôn').fill('Private street');
  await page.getByRole('button', { name: 'Lưu địa chỉ' }).click();
  await expect(page.getByText('Đã lưu địa chỉ')).toBeVisible();
  await expect(page.getByRole('listitem').filter({ hasText: 'Private person' })).toBeFocused();
  await page.getByRole('link', { name: /^Sửa/ }).click();
  await page.getByLabel('Số nhà, đường, thôn').fill('Private and not sent');

  const kept = await page.evaluate(async () =>
    JSON.stringify([
      Object.entries(localStorage),
      Object.entries(sessionStorage),
      await indexedDB.databases(),
      await caches.keys(),
      history.state,
      document.cookie.replace(/=[^;]*/g, ''),
    ]),
  );
  expect(kept).not.toMatch(/Private|0912345678|example\.test/);
  expect(said.every((text) => text === '"changed"')).toBe(true);
  site.backend.endSessionsOf(EMAIL);
  await page.evaluate(() => window.dispatchEvent(new Event('visibilitychange')));
  await expect(page.getByRole('heading', { name: 'Đăng nhập' })).toBeVisible();
  await expect(page.locator('body')).not.toContainText('Private');
  await page.goBack();
  await expect(page.locator('body')).not.toContainText('Private');
});
