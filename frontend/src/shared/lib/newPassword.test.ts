import { expect, it } from 'vitest';
import { whyImpossible, whyNoNewPassword } from './newPassword';

interface Vector {
  name: string;
  password: string;
  problem: 'short' | 'long' | 'malformed' | null;
}

// PasswordPolicyTests.java reads the same file. The image build has only this folder, but runs no tests.
const files = import.meta.glob<Vector[]>(
  '../../../../backend/src/test/resources/password-vectors.json',
  { eager: true, import: 'default' },
);
const vectors = Object.values(files).flat();

const text = {
  short: /^Cần thêm \d+ ký tự\.$/,
  long: /^Mật khẩu quá dài\.$/,
  malformed: /^Mật khẩu có ký tự không hợp lệ\.$/,
};

it('has the cases of the backend', () => {
  expect(vectors.length).toBeGreaterThanOrEqual(20);
});

it.each(vectors)('decides like the backend: $name', ({ password, problem }) => {
  const result = whyNoNewPassword(password);
  if (problem === null) expect(result).toBeUndefined();
  else expect(result).toMatch(text[problem]);

  // For a login there is no minimum.
  expect(whyImpossible(password)).toBe(problem === 'short' ? undefined : result);
});

it('says how many characters are missing', () => {
  expect(whyNoNewPassword('')).toBe('Hãy nhập mật khẩu.');
  expect(whyNoNewPassword('ế'.repeat(9))).toBe('Cần thêm 6 ký tự.');
  expect(whyNoNewPassword('😀'.repeat(14))).toBe('Cần thêm 1 ký tự.');
});
