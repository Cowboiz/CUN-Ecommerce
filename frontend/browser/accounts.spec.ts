import type { BrowserContext, Page } from '@playwright/test';
import { test } from '@playwright/test';
import { startDelayingProxy } from './delayingProxy';
import { expect, logIn, logOut, showsProfile, startSite, watch } from './site';

/*
 * Several tabs and two accounts, where the order of the requests decides. One test with steps, because nginx and the backend
 * limit how often one computer may register and log in: it registers twice and logs in seven times.
 *
 * With CUN_URL it runs against the real system (scripts/test-stack.ps1): nginx, backend and PostgreSQL. Without it, it runs
 * against the model, which only shows that the test itself works.
 */
const ADDRESSES = '/api/v1/me/addresses';
const PASSWORD_PATH = '/api/v1/me/password';
const LOGOUT = '/api/v1/auth/logout';
const LIST = '/account/addresses';
const OLD_STREET = 'Số 1, đường của An';

const url = process.env.CUN_URL;
const passwords = {
  first: process.env.CUN_TEST_PASSWORD ?? 'a password of the model',
  second: process.env.CUN_TEST_NEW_PASSWORD ?? 'another password of the model',
};

const showsLogin = (page: Page) =>
  expect(page.getByRole('heading', { name: 'Đăng nhập' })).toBeVisible();
const showsList = (page: Page) =>
  expect(page.getByRole('heading', { level: 1, name: 'Địa chỉ' })).toBeVisible();

async function fillPasswords(page: Page, present: string, next: string) {
  await page.getByLabel('Mật khẩu hiện tại').fill(present);
  await page.getByLabel('Mật khẩu mới').fill(next);
}

test('two tabs and two accounts never mix', async ({ context, browser }) => {
  test.setTimeout(90_000);
  const model = url === undefined ? await startSite() : undefined;
  const proxy = await startDelayingProxy(url ?? model?.url ?? '');
  const complaints: string[][] = [];
  const openTab = async (path: string, where: BrowserContext = context) => {
    const page = await where.newPage();
    complaints.push(watch(page, proxy.url));
    await page.goto(proxy.url + path);
    return page;
  };
  /** What went to the server during the work. */
  const during = async (work: () => Promise<unknown>) => {
    const start = proxy.log.length;
    await work();
    return proxy.log.slice(start);
  };
  /** Long enough for a request that must not come. */
  const pause = (page: Page) => page.waitForTimeout(400);

  const now = Date.now().toString();
  const [an, binh] = [`an-${now}@example.test`, `binh-${now}@example.test`];
  const register = async (page: Page, displayName: string, email: string) => {
    await page.goto(`${proxy.url}/register?next=/account/profile`);
    await page.getByLabel('Tên hiển thị').fill(displayName);
    await page.getByLabel('Email').fill(email);
    await page.getByLabel('Mật khẩu', { exact: true }).fill(passwords.first);
    await page.getByRole('button', { name: 'Tạo tài khoản' }).click();
    await showsProfile(page, email);
  };

  const a = await openTab('/login');
  await register(a, 'Bình', binh);
  await logOut(a);
  await showsLogin(a);
  await register(a, 'An', an);
  const b = await openTab('/account/profile');
  await showsProfile(b, an);

  await test.step('7: a new name in one tab reaches the other one', async () => {
    await a.getByLabel('Tên hiển thị').fill('An Nhiên');
    await a.getByRole('button', { name: 'Lưu' }).click();
    await expect(a.getByText('Đã lưu tên hiển thị')).toBeVisible();
    await expect(b.getByRole('button', { name: 'Tài khoản: An Nhiên' })).toBeVisible();
  });

  await a.goto(`${proxy.url}${LIST}/new`);
  await a.getByLabel('Người nhận').fill('An');
  await a.getByLabel('Số điện thoại').fill('0912345678');
  await a.getByLabel('Tỉnh / Thành phố').fill('Thành phố Ví Dụ');
  await a.getByLabel('Xã / Phường / Đặc khu').fill('Phường Ví Dụ');
  await a.getByLabel('Số nhà, đường, thôn').fill(OLD_STREET);
  await a.getByRole('button', { name: 'Lưu địa chỉ' }).click();
  await expect(a.getByText(OLD_STREET)).toBeVisible();

  await test.step('6 and 8: a password change reads the data again here, and ends the login elsewhere', async () => {
    const elsewhere = await browser.newContext({ locale: 'vi-VN' });
    const other = await openTab(`/login?next=${LIST}`, elsewhere);
    await logIn(other, an, passwords.first);
    await expect(other.getByText(OLD_STREET)).toBeVisible();

    await fillPasswords(b, passwords.first, passwords.second);
    const sent = await during(async () => {
      await b.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await expect(b.getByText('Đã đổi mật khẩu')).toBeVisible();
      await expect.poll(() => proxy.log.at(-1)).toBe(`GET ${ADDRESSES}`);
    });
    // Tab B has no addresses open, so it was tab A that has read them.
    expect(sent.filter((line) => line === `GET ${ADDRESSES}`)).toHaveLength(1);
    await expect(a.getByText(OLD_STREET)).toBeVisible();

    await other.getByRole('link', { name: 'Hồ sơ' }).first().click();
    await other.reload();
    await showsLogin(other);
    await expect(other.locator('body')).not.toContainText(an);
    await elsewhere.close();
  });

  await test.step('1: a logout during a password change waits, and then ends nothing by itself', async () => {
    await fillPasswords(b, passwords.second, passwords.first);
    const change = proxy.hold('answer', 'PUT', PASSWORD_PATH);
    const sent = await during(async () => {
      await b.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await change.arrived;
      await logOut(a);
      await pause(a);
      change.release();
      await expect(b.getByText('Đã đổi mật khẩu')).toBeVisible();
      await expect(a.getByText('Phiên đăng nhập đã thay đổi')).toBeVisible();
    });
    expect(sent.slice(0, 2)).toEqual([`PUT ${PASSWORD_PATH}`, 'GET /api/v1/auth/me']);
    expect(sent).not.toContain(`POST ${LOGOUT}`);
    await expect(a.getByText(OLD_STREET)).toBeVisible();
  });

  await test.step('2: a password change during a logout is not sent', async () => {
    await b.reload();
    await fillPasswords(b, passwords.first, passwords.second);
    const logout = proxy.hold('request', 'POST', LOGOUT);
    const sent = await during(async () => {
      await a.reload();
      await expect(a.getByText(OLD_STREET)).toBeVisible();
      await logOut(a);
      await logout.arrived;
      await b.getByRole('button', { name: 'Đổi mật khẩu' }).click();
      await pause(b);
      logout.release();
      await showsLogin(a);
      await showsLogin(b);
    });
    expect(sent).toContain(`POST ${LOGOUT}`);
    expect(sent).not.toContain(`PUT ${PASSWORD_PATH}`);
    // The password is still the one of before.
    await logIn(b, an, passwords.first);
    await showsProfile(b, an);
  });

  await test.step('4: a form of An is not sent after the login of Bình, even by a tab that has heard nothing', async () => {
    const deaf = await context.newPage();
    complaints.push(watch(deaf, proxy.url));
    await deaf.addInitScript(() => {
      Object.defineProperty(BroadcastChannel.prototype, 'onmessage', { set: () => undefined });
    });
    for (const page of [a, deaf]) {
      await page.goto(proxy.url + LIST);
      await page.getByRole('link', { name: /^Sửa/ }).click();
      await page.getByLabel('Số nhà, đường, thôn').fill('Bí mật chưa gửi');
    }

    const sent = await during(async () => {
      await logOut(b);
      await showsLogin(b);
      await showsLogin(a);
      await logIn(b, binh, passwords.first);
      await showsProfile(b, binh);
      await expect(a.locator('body')).not.toContainText(/Bí mật|đường của An/);

      await expect(deaf.getByLabel('Số nhà, đường, thôn')).toHaveValue('Bí mật chưa gửi');
      await deaf.getByRole('button', { name: 'Lưu địa chỉ' }).click();
      await expect(deaf.getByRole('button', { name: 'Tài khoản: Bình' })).toBeVisible();
      await pause(deaf);
    });
    expect(sent.filter((line) => line.startsWith('PUT'))).toEqual([]);
    await expect(deaf.getByText('Bí mật chưa gửi')).toBeHidden();
    await deaf.close();
  });

  await test.step('5: the session changes before a request for private data reaches the server', async () => {
    const list = proxy.hold('request', 'GET', ADDRESSES);
    await a.goto(proxy.url + LIST);
    await list.arrived;
    await logOut(b);
    await showsLogin(b);
    await logIn(b, an, passwords.first);
    await showsProfile(b, an);
    list.release();
    await showsList(a);
    // Of An again, and unchanged by the step before.
    await expect(a.getByText(OLD_STREET)).toBeVisible();
  });

  await test.step('3: a late answer of the session before does not come back', async () => {
    const list = proxy.hold('answer', 'GET', ADDRESSES);
    await a.reload();
    await list.arrived;
    await logOut(b);
    await showsLogin(b);
    await logIn(b, binh, passwords.first);
    await showsProfile(b, binh);
    list.release();
    await showsList(a);
    await expect(a.getByText('Chưa có địa chỉ nào')).toBeVisible();
    await pause(a);
    await expect(a.locator('body')).not.toContainText(OLD_STREET);
    await expect(a.getByRole('button', { name: 'Tài khoản: Bình' })).toBeVisible();
  });

  // Leaves no session behind: a later check of the script counts them.
  await logOut(b);
  await showsLogin(a);
  proxy.close();
  model?.close();
  expect(model?.backend.overlaps ?? []).toEqual([]);
  expect(complaints.flat(), 'complaints of the browser').toEqual([]);
});
