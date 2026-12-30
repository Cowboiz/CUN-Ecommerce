import { expect, type Page, test } from '@playwright/test';
import { logIn, policyOfNginx, watch } from './site';

/*
 * One person from the registration to a new password, in the real system: nginx, backend, PostgreSQL and Mailpit. One journey and
 * not many tests, because nginx and the backend limit how often one computer may register, log in and ask for emails.
 */
function setting(name: string): string {
  const value = process.env[name];
  if (!value) throw new Error(`${name} is missing. scripts/test-stack.ps1 sets it.`);
  return value;
}

const showsLogin = (page: Page) =>
  expect(page.getByRole('heading', { name: 'Đăng nhập' })).toBeVisible();
async function showsAccount(page: Page, email: string) {
  await expect(page.getByRole('heading', { name: 'Tài khoản', exact: true })).toBeVisible();
  await expect(page.getByRole('main')).toContainText(email);
}

test('registers, logs out in two tabs, resets the password and logs in', async ({ context }) => {
  const [url, mail, password, newPassword] = [
    'CUN_URL',
    'CUN_MAIL_URL',
    'CUN_TEST_PASSWORD',
    'CUN_TEST_NEW_PASSWORD',
  ].map(setting) as [string, string, string, string];
  const email = `browser-${Date.now().toString()}@example.test`;
  const complaints: string[][] = [];
  const openTab = async (path: string) => {
    const page = await context.newPage();
    complaints.push(watch(page, url));
    const answer = await page.goto(url + path);
    expect(answer?.headers()['content-security-policy']).toBe(policyOfNginx());
    return page;
  };

  const a = await openTab('/account/profile');
  await showsLogin(a);
  await a.getByRole('link', { name: 'Đăng ký' }).click();
  await a.getByLabel('Tên hiển thị').fill('Người thử');
  await a.getByLabel('Email').fill(email);
  await a.getByLabel('Mật khẩu', { exact: true }).fill(password);
  await a.getByRole('button', { name: 'Tạo tài khoản' }).click();
  await showsAccount(a, email);

  const session = (await context.cookies()).find(({ name }) => name === 'CUN_SESSION');
  expect(session).toMatchObject({ httpOnly: true, sameSite: 'Lax' });
  const b = await openTab('/account/profile');
  await showsAccount(b, email);
  await b.getByRole('button', { name: 'Đăng xuất' }).click();
  await showsLogin(b);
  await showsLogin(a);
  await b.close();

  await a.getByRole('link', { name: 'Quên mật khẩu?' }).click();
  // The old page stays for some milliseconds, and it has a field with the same name.
  await expect(a.getByRole('heading', { name: 'Quên mật khẩu' })).toBeVisible();
  await a.getByLabel('Email').fill(email);
  await a.getByRole('button', { name: 'Gửi liên kết' }).click();
  await expect(a.getByRole('heading', { name: 'Hãy kiểm tra email' })).toBeVisible();
  let link: string | undefined;
  await expect
    .poll(async () => {
      const search = `${mail}/view/latest.txt?query=${encodeURIComponent(`to:${email}`)}`;
      link = /^\S+\/reset-password#token=[\w-]{43}\s*$/m.exec(
        await (await fetch(search)).text(),
      )?.[0];
      // Only whether there is one: a report must not show it.
      return link !== undefined;
    })
    .toBe(true);

  const address = new URL((link ?? '').trim());
  expect(address.origin).toBe(url);
  const c = await openTab(address.pathname + address.hash);
  await c.getByLabel('Mật khẩu mới', { exact: true }).fill(newPassword);
  expect(new URL(c.url()).hash).toBe('');
  await c.getByRole('button', { name: 'Đặt mật khẩu' }).click();
  await expect(c.getByRole('status')).toContainText('Đã đổi mật khẩu');

  await logIn(c, email, password);
  await expect(c.getByRole('alert')).toContainText('Email hoặc mật khẩu không đúng.');
  await logIn(c, email, newPassword);
  await showsAccount(c, email);
  // The confirmation in this tab also names the address, so it proves nothing about the login.
  await a.goto(`${url}/account/profile`);
  await showsAccount(a, email);
  // Leaves no session behind: a later check of the script counts them.
  await c.getByRole('button', { name: 'Đăng xuất' }).click();
  await showsLogin(c);
  await showsLogin(a);
  expect(complaints.flat(), 'complaints of the browser').toEqual([]);
});
