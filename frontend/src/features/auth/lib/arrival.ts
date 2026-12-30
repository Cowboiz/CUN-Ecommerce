import { useOutletContext } from 'react-router';

/** Why somebody comes to the login page. In memory only: the state of the browser history survives on the disk. */
export type Arrival = { reason: 'registered'; email: string } | { reason: 'password-reset' };

export interface AuthContext {
  arrival: Arrival | undefined;
  setArrival: (arrival: Arrival | undefined) => void;
}

export function useAuthContext(): AuthContext {
  return useOutletContext<AuthContext>();
}
