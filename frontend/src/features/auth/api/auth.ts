import { sendJson } from '../../../shared/api/client';
import type {
  LoginRequestWritable,
  NewPasswordRequest,
  PasswordResetRequest,
  RegisterRequestWritable,
} from '../../../shared/api/generated/types.gen';
import { parseUser } from '../../../shared/session/currentUser';

// The token comes from the coordinator of the session. Call these only through it.

export const register = (body: RegisterRequestWritable) => (csrfToken: string) =>
  sendJson('POST', '/api/v1/auth/register', 201, { csrfToken, body, parse: parseUser });

export const login = (body: LoginRequestWritable) => (csrfToken: string) =>
  sendJson('POST', '/api/v1/auth/login', 200, { csrfToken, body, parse: parseUser });

export const logout = (csrfToken: string) =>
  sendJson('POST', '/api/v1/auth/logout', 204, { csrfToken });

export const requestPasswordReset = (body: PasswordResetRequest) => (csrfToken: string) =>
  sendJson('POST', '/api/v1/auth/password-reset-requests', 202, { csrfToken, body });

export const resetPassword = (body: NewPasswordRequest) => (csrfToken: string) =>
  sendJson('POST', '/api/v1/auth/password-resets', 204, { csrfToken, body });
