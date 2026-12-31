import { expect, it } from 'vitest';
import { ACCOUNT, loginPath, nextParameter, returnPath } from './returnPath';

it.each([
  '/account/addresses',
  '/account/orders?page=2',
  '/products/ao-thun_1/?color=xanh%20l%C3%A1',
])('keeps a page of CUN: %s', (next) => {
  expect(returnPath(next)).toBe(next);
});

it.each([
  ['nothing', null],
  ['empty', ''],
  ['another site', 'https://evil.example/'],
  ['without a protocol', '//evil.example'],
  ['three slashes', '///evil.example'],
  ['a backslash, which browsers read as a slash', '/\\evil.example'],
  ['two backslashes', '\\\\evil.example'],
  ['encoded slash', '/%2Fevil.example'],
  ['encoded backslash', '/%5Cevil.example'],
  ['encoded twice', '/%252Fevil.example'],
  ['a tab, which browsers remove', '/\t/evil.example'],
  ['a line break', '/\n/evil.example'],
  ['an encoded line break', '/account%0d%0a'],
  ['a NUL', '/account\0'],
  ['a space in front', ' //evil.example'],
  ['a name and password', '/@evil.example'],
  ['script', 'javascript:alert(1)'],
  ['data', 'data:text/html,x'],
  ['parent folder', '/account/../login'],
  ['encoded parent folder', '/account/%2e%2e/login'],
  ['relative', 'account/profile'],
  ['a fragment', '/account#token=x'],
  ['the start page alone', '/'],
  ['login again', '/login'],
  ['login again, in capital letters', '/LOGIN'],
  ['login with its own next', '/login?next=/login'],
  ['login with a slash', '/login/'],
  ['registration', '/register'],
  ['forgotten password', '/forgot-password'],
  ['reset', '/reset-password?x=1'],
  ['API', '/api/v1/auth/logout'],
  ['too long', `/${'a'.repeat(300)}`],
  ['letters that look like others', '/аccount'],
])('goes to the account page instead of: %s', (_, next) => {
  expect(returnPath(next)).toBe(ACCOUNT);
});

it('survives the way through an address', () => {
  const next = '/account/orders?page=2&sort=new';
  const address = new URL(loginPath(next), 'https://cun.example');

  expect(address.pathname).toBe('/login');
  expect(returnPath(address.searchParams.get('next'))).toBe(next);
  expect(loginPath(ACCOUNT)).toBe('/login');
  expect(nextParameter('//evil.example')).toBe('');
});
