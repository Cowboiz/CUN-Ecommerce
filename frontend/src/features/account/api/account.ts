import { getJson, isRecord, sendJson } from '../../../shared/api/client';
import type {
  Address,
  AddressRequest,
  PasswordChangeRequest,
  ProfileRequest,
} from '../../../shared/api/generated/types.gen';
import { parseUser } from '../../../shared/session/currentUser';

// The token comes from the coordinator of the session. Call these only through useAccount().

export const changeProfile = (body: ProfileRequest) => (csrfToken: string) =>
  sendJson('PATCH', '/api/v1/me', 200, { csrfToken, body, parse: parseUser });

export const changePassword = (body: PasswordChangeRequest) => (csrfToken: string) =>
  sendJson('PUT', '/api/v1/me/password', 204, { csrfToken, body });

const ADDRESSES = '/api/v1/me/addresses';

export const getAddresses = async () => (await getJson(ADDRESSES, { parse: parseAddresses })).data;

export const addAddress = (body: Required<AddressRequest>) => (csrfToken: string) =>
  sendJson('POST', ADDRESSES, 201, { csrfToken, body, parse: parseAddress });

export const replaceAddress = (id: string, body: Required<AddressRequest>) => (csrfToken: string) =>
  sendJson('PUT', `${ADDRESSES}/${id}`, 200, { csrfToken, body, parse: parseAddress });

export const deleteAddress = (id: string) => (csrfToken: string) =>
  sendJson('DELETE', `${ADDRESSES}/${id}`, 204, { csrfToken });

/** Becomes a part of the path, so nothing else may be in it. */
const ID = /^[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}$/;

function parseAddress(body: unknown): Address | undefined {
  if (!isRecord(body)) return undefined;
  const { id, recipient, phone, province, ward, street, isDefault } = body;
  return typeof id === 'string' &&
    ID.test(id) &&
    typeof recipient === 'string' &&
    typeof phone === 'string' &&
    typeof province === 'string' &&
    typeof ward === 'string' &&
    typeof street === 'string' &&
    typeof isDefault === 'boolean'
    ? { id, recipient, phone, province, ward, street, isDefault }
    : undefined;
}

/** One wrong entry makes the whole answer wrong: a list with a gap would look complete. */
function parseAddresses(body: unknown): Address[] | undefined {
  if (!isRecord(body) || !Array.isArray(body.items)) return undefined;
  const items = body.items.map(parseAddress);
  return items.every((item) => item !== undefined) ? items : undefined;
}
