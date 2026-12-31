import { whyImpossible, whyNoNewPassword } from '../../../shared/lib/newPassword';
import { z } from '../../../shared/lib/zod';

/** A rule as a function that says what is wrong, or undefined. */
const text = (problemOf: (value: string) => string | undefined) =>
  z.string().check((context) => {
    const message = problemOf(context.value);
    if (message !== undefined) {
      context.issues.push({ code: 'custom', message, input: context.value });
    }
  });

// The pattern of docs/openapi.json. The backend removes spaces at the ends itself.
const EMAIL = /^[!-?A-~]+@[!-?A-~]+$/;
const email = text((value) => {
  const address = value.trim();
  if (address === '') return 'Hãy nhập email.';
  return address.length <= 254 && EMAIL.test(address)
    ? undefined
    : 'Hãy nhập email theo dạng ten@example.com.';
});

const DISPLAY_NAME = /^[^\p{Cc}\p{Cs}]{1,100}$/u;
const displayName = text((value) => {
  const name = value.trim();
  if (name === '') return 'Hãy nhập tên hiển thị.';
  return DISPLAY_NAME.test(name)
    ? undefined
    : 'Tên có tối đa 100 ký tự và không có ký tự điều khiển.';
});

const newPassword = text(whyNoNewPassword);

/** Not the rules for new passwords: whoever has an older, shorter one must be able to log in. */
const presentPassword = text((value) =>
  value === '' ? 'Hãy nhập mật khẩu.' : whyImpossible(value),
);

export const loginSchema = z.object({ email, password: presentPassword });
export const registerSchema = z.object({ displayName, email, password: newPassword });
export const forgotPasswordSchema = z.object({ email });
export const newPasswordSchema = z.object({ newPassword });
