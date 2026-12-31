import { useOutletContext } from 'react-router';
import type { Address } from '../../../shared/api/generated/types.gen';
import { useAccountQuery, useForgetData } from '../../../shared/session/account';
import { getAddresses } from '../api/account';

/** As in the backend, which decides. */
export const MAX_ADDRESSES = 20;
export const LIST = '/account/addresses';

export const useAddresses = () => useAccountQuery('addresses', getAddresses);
export const useForgetAddresses = () => useForgetData('addresses');

/** What a form has to tell the list. In memory only: the state of the browser history survives on the disk. */
export type Notice = { result: 'saved'; id: string } | { result: 'deleted' } | { result: 'gone' };

export interface AddressesContext {
  notice: Notice | undefined;
  setNotice: (notice: Notice | undefined) => void;
}

export const useAddressesContext = () => useOutletContext<AddressesContext>();

/** Whether somebody has changed it since. Compares everything that a saved form would overwrite. */
export function isSameAddress(a: Address, b: Address): boolean {
  return (
    a.id === b.id &&
    a.recipient === b.recipient &&
    a.phone === b.phone &&
    a.province === b.province &&
    a.ward === b.ward &&
    a.street === b.street &&
    a.isDefault === b.isDefault
  );
}
