import { displayName, newPassword, presentPassword, text } from '../../../shared/lib/fields';
import { z } from '../../../shared/lib/zod';

// The pattern of docs/openapi.json. The backend removes spaces at the ends itself.
const EMAIL = /^[!-?A-~]+@[!-?A-~]+$/;
const email = text((value) => {
  const address = value.trim();
  if (address === '') return 'Hãy nhập email.';
  return address.length <= 254 && EMAIL.test(address)
    ? undefined
    : 'Hãy nhập email theo dạng ten@example.com.';
});

export const loginSchema = z.object({ email, password: presentPassword });
export const registerSchema = z.object({ displayName, email, password: newPassword });
export const forgotPasswordSchema = z.object({ email });
export const newPasswordSchema = z.object({ newPassword });
