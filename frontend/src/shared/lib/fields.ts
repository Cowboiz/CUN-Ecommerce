import { whyImpossible, whyNoNewPassword } from './newPassword';
import { z } from './zod';

/** A rule as a function that says what is wrong, or undefined. */
export const text = (problemOf: (value: string) => string | undefined) =>
  z.string().check((context) => {
    const message = problemOf(context.value);
    if (message !== undefined) {
      context.issues.push({ code: 'custom', message, input: context.value });
    }
  });

/**
 * One line that somebody typed, as in PlainText.java: code points are counted after spaces at the ends are gone, and control
 * characters and half characters are refused.
 */
export const line = (missing: string, max: number, wrong: string) => {
  const pattern = new RegExp(`^[^\\p{Cc}\\p{Cs}]{1,${max.toString()}}$`, 'u');
  return text((value) => {
    const typed = value.trim();
    if (typed === '') return missing;
    return pattern.test(typed) ? undefined : wrong;
  });
};

export const displayName = line(
  'Hãy nhập tên hiển thị.',
  100,
  'Tên có tối đa 100 ký tự và không có ký tự điều khiển.',
);

export const newPassword = text(whyNoNewPassword);

/** Not the rules for new passwords: whoever has an older, shorter one must be able to use it. */
export const presentPassword = text((value) =>
  value === '' ? 'Hãy nhập mật khẩu.' : whyImpossible(value),
);
