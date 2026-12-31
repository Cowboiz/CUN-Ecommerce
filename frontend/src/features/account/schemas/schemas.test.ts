import { describe, expect, it } from 'vitest';
import { plainPhone, readablePhone } from '../lib/phone';
import { addressSchema, passwordSchema, profileSchema } from './schemas';

/** The first message for each field. */
function problems(
  schema: typeof addressSchema | typeof passwordSchema | typeof profileSchema,
  value: unknown,
) {
  const issues = schema.safeParse(value).error?.issues ?? [];
  return Object.fromEntries(issues.map(({ path, message }) => [path.join('.'), message]));
}

const address = {
  recipient: 'Nguyễn Văn An',
  phone: '0912345678',
  province: 'Thành phố Ví Dụ',
  ward: 'Phường Ví Dụ',
  street: 'Số 12, đường Ví Dụ',
  isDefault: false,
};

describe('phone', () => {
  // As in AddressRequest.java and the constraint of the table.
  it.each([
    ['0912345678', '0912345678'],
    ['+84 91 234 56 78', '0912345678'],
    ['091.234.5678', '0912345678'],
    ['0312345678', '0312345678'],
    ['024 1234 5678', '02412345678'],
    ['+842412345678', '02412345678'],
    ['0912\u00a0345\u2009678', '0912345678'],
  ])('%s is sent as %s', (typed, sent) => {
    expect(problems(addressSchema, { ...address, phone: typed })).toEqual({});
    expect(plainPhone(typed)).toBe(sent);
  });

  it.each([
    '09012',
    '09123456789',
    '0112345678',
    '0241234567',
    '84912345678',
    '091234567a',
    '091-234-5678',
    '٠٩١٢٣٤٥٦٧٨',
  ])('%s is refused with both kinds of numbers in the text', (typed) => {
    expect(problems(addressSchema, { ...address, phone: typed }).phone).toMatch(
      /di động 10 chữ số.*số bàn 11 chữ số/,
    );
  });

  it('is shown in groups', () => {
    expect([readablePhone('0912345678'), readablePhone('02412345678')]).toEqual([
      '091 234 5678',
      '024 1234 5678',
    ]);
  });
});

describe('lines of text', () => {
  it.each([
    ['recipient', 100],
    ['province', 100],
    ['ward', 100],
    ['street', 200],
  ])('%s has 1 to %i characters, counted as the backend does', (name, max) => {
    const check = (text: string) => problems(addressSchema, { ...address, [name]: text });
    // An emoji is one character, but two units of JavaScript.
    expect(check(` ${'😀'.repeat(max)} `)).toEqual({});
    expect(check('😀'.repeat(max + 1))[name]).toContain(`Tối đa ${max.toString()} ký tự`);
    expect(check('   ')[name]).toMatch(/^Hãy nhập /);
    expect(check('a\u0007b')[name]).toContain('ký tự điều khiển');
    expect(check('a\ud800b')[name]).toContain('ký tự điều khiển');
  });

  it('the display name follows the same rule', () => {
    expect(problems(profileSchema, { displayName: 'x'.repeat(100) })).toEqual({});
    expect(problems(profileSchema, { displayName: 'x'.repeat(101) })).toHaveProperty('displayName');
    expect(problems(profileSchema, { displayName: ' ' })).toHaveProperty('displayName');
  });
});

describe('passwords', () => {
  const check = (currentPassword: string, newPassword: string) =>
    problems(passwordSchema, { currentPassword, newPassword });

  it('the present one may be short, the new one may not', () => {
    expect(check('short', 'x'.repeat(15))).toEqual({});
    expect(check('short', 'x'.repeat(14))).toEqual({ newPassword: 'Cần thêm 1 ký tự.' });
    expect(check('', '')).toEqual({
      currentPassword: 'Hãy nhập mật khẩu.',
      newPassword: 'Hãy nhập mật khẩu.',
    });
  });

  it('both have at most 72 bytes after NFC', () => {
    // Three bytes each, also when they are typed as a letter with two marks.
    const composed = 'ế'.repeat(24);
    expect(check(composed, composed.normalize('NFD'))).toEqual({});
    expect(check(`${composed}a`, `${composed}a`)).toEqual({
      currentPassword: 'Mật khẩu quá dài.',
      newPassword: 'Mật khẩu quá dài.',
    });
  });

  it('spaces belong to them', () => {
    expect(check(' ', `${' '.repeat(7)}x${' '.repeat(7)}`)).toEqual({});
  });
});
