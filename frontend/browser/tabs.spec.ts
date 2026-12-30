import type { Page } from '@playwright/test';
import { gate, PASSWORD, problem } from '../test/fakeBackend';
import { expect, logIn, test } from './site';

const AN = 'an@example.test';
const BINH = 'binh@example.test';
const LOGIN = '/api/v1/auth/login';
const LOGOUT = '/api/v1/auth/logout';
const ME = '/api/v1/auth/me';

const shows = (page: Page, email: string) => expect(page.getByRole('main')).toContainText(email);
const showsLogin = (page: Page) =>
  expect(page.getByRole('heading', { name: 'Đăng nhập' })).toBeVisible();
const logOut = (page: Page) => page.getByRole('button', { name: 'Đăng xuất' }).click();

test('two logins at the same time: the second one is not sent, and both tabs show the same user', async ({
  site,
  openTab,
}) => {
  const [a, b] = [await openTab('/login'), await openTab('/login')];
  const slow = gate();
  site.backend.afterNext(LOGIN, slow.step);

  await logIn(a, AN, PASSWORD);
  await slow.arrived;
  await logIn(b, BINH, PASSWORD);
  await expect(b.getByRole('button', { name: 'Đang đăng nhập…' })).toBeVisible();
  slow.open();

  await shows(a, AN);
  await shows(b, AN);
  expect(site.backend.log.filter((line) => line.startsWith(`POST ${LOGIN}`))).toHaveLength(1);
});

test('a logout and a login as somebody else reach the other tab', async ({ site, openTab }) => {
  const a = await openTab('/login');
  await logIn(a, AN, PASSWORD);
  await shows(a, AN);
  const b = await openTab('/account/profile');
  await shows(b, AN);

  await logOut(a);
  await showsLogin(a);
  await showsLogin(b);
  await logIn(b, BINH, PASSWORD);

  await shows(b, BINH);
  await shows(a, BINH);
  await expect(a.getByRole('main')).not.toContainText(AN);
  expect(site.backend.log.filter((line) => line.startsWith(`POST ${LOGOUT}`))).toEqual([
    `POST ${LOGOUT} an`,
  ]);
});

test('a slow check does not bring the user back after a logout in another tab', async ({
  site,
  openTab,
}) => {
  const a = await openTab('/login');
  await logIn(a, AN, PASSWORD);
  await shows(a, AN);
  const slow = gate();
  site.backend.afterNext(ME, slow.step);
  const b = await openTab('/account/profile');
  await slow.arrived;

  await logOut(a);
  await expect(a.getByRole('button', { name: 'Đang đăng xuất…' })).toBeVisible();
  slow.open();

  await showsLogin(a);
  await showsLogin(b);
});

test('a tab that is closed in the middle of its login does not block the other one', async ({
  site,
  openTab,
}) => {
  const [a, b] = [await openTab('/login'), await openTab('/login')];
  const never = gate();
  site.backend.beforeNext(LOGIN, async () => {
    await never.step();
    return problem(503, 'UNAVAILABLE');
  });

  await logIn(a, AN, PASSWORD);
  await never.arrived;
  await a.close();
  // Here the abandoned login has failed. Had it worked, the other tab would find that user and send nothing.
  never.open();
  await logIn(b, BINH, PASSWORD);

  await shows(b, BINH);
});

test('a session that ended while nobody was looking is noticed when the tab is used again', async ({
  site,
  openTab,
}) => {
  const a = await openTab('/login');
  await logIn(a, AN, PASSWORD);
  await shows(a, AN);
  site.backend.endSessionsOf(AN);

  await a.evaluate(() => window.dispatchEvent(new Event('visibilitychange')));

  await showsLogin(a);
});

test('the tabs of two browser windows without common cookies do not know each other', async ({
  site,
  openTab,
  browser,
}) => {
  const a = await openTab('/login');
  await logIn(a, AN, PASSWORD);
  await shows(a, AN);

  const other = await browser.newContext();
  const b = await other.newPage();
  await b.goto(`${site.url}/account/profile`);

  await showsLogin(b);
  await shows(a, AN);
  await other.close();
});
