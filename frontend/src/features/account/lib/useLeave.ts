import { useEffect, useRef } from 'react';
import { useNavigate } from 'react-router';
import { LIST, type Notice, useAddressesContext, useForgetAddresses } from './addresses';

/** The way from a form back to the list, with something to tell. The list is read again in any case. */
export function useLeave() {
  const navigate = useNavigate();
  const forget = useForgetAddresses();
  const { setNotice } = useAddressesContext();
  const isShown = useRef(false);

  useEffect(() => {
    isShown.current = true;
    // What the list has said before belongs to something else.
    setNotice(undefined);
    return () => {
      isShown.current = false;
    };
  }, [setNotice]);

  return {
    forget,
    leave: (notice: Notice) => {
      forget();
      // A late answer does not lead away from another page.
      if (!isShown.current) return;
      setNotice(notice);
      void navigate(LIST);
    },
  };
}
