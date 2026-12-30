import type { User } from '../api/generated/types.gen';
import { ApiError, getJson, isRecord } from '../api/client';

const ROLES = ['CUSTOMER', 'SELLER', 'ADMIN'] as const;

/** Generated types say what the contract promises. This checks what has arrived. */
export function parseUser(body: unknown): User | undefined {
  if (!isRecord(body)) return undefined;
  const { id, email, displayName, roles } = body;
  if (typeof id !== 'string' || typeof email !== 'string' || typeof displayName !== 'string') {
    return undefined;
  }
  if (id === '' || !Array.isArray(roles)) return undefined;
  const known = ROLES.filter((role) => roles.includes(role));
  return known.length === roles.length ? { id, email, displayName, roles: known } : undefined;
}

/** Null is a guest. Every other failure is thrown, because it says nothing about the login. */
export async function getCurrentUser(): Promise<User | null> {
  try {
    return (await getJson('/api/v1/auth/me', { parse: parseUser })).data;
  } catch (error) {
    if (error instanceof ApiError && error.status === 401 && error.code === 'UNAUTHENTICATED') {
      return null;
    }
    throw error;
  }
}
