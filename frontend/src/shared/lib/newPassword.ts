/** The rules of the backend (PasswordPolicy.java). It checks again and alone knows which passwords are too common. */
const MIN_CHARACTERS = 15;
/** Bcrypt ignores everything after them. */
const MAX_BYTES = 72;

/** Why no account can have this password, or undefined. Also for logging in, where the minimum does not apply. */
export function whyImpossible(password: string): string | undefined {
  // Half of a character. The backend refuses it, because UTF-8 cannot express it.
  if (!password.isWellFormed()) return 'Mật khẩu có ký tự không hợp lệ.';
  // Bytes, not letters: "ế" has three.
  const bytes = new TextEncoder().encode(password.normalize('NFC')).length;
  return bytes > MAX_BYTES ? 'Mật khẩu quá dài.' : undefined;
}

/** What is wrong with a new password, or undefined. Never trimmed: spaces belong to it. */
export function whyNoNewPassword(password: string): string | undefined {
  if (password === '') return 'Hãy nhập mật khẩu.';
  const impossible = whyImpossible(password);
  if (impossible) return impossible;
  // Code points after NFC, as the backend counts. "length" would count an emoji as two.
  const missing = MIN_CHARACTERS - Array.from(password.normalize('NFC')).length;
  return missing > 0 ? `Cần thêm ${missing.toString()} ký tự.` : undefined;
}
