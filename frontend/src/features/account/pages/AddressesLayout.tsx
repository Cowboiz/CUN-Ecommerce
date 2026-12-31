import { useState } from 'react';
import { Outlet } from 'react-router';
import type { AddressesContext, Notice } from '../lib/addresses';

/** Around the list and its forms. Remembers what a form has to tell the list. */
export function AddressesLayout() {
  const [notice, setNotice] = useState<Notice>();
  return <Outlet context={{ notice, setNotice } satisfies AddressesContext} />;
}
