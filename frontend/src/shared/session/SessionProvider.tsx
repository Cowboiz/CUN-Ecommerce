import { useQuery } from '@tanstack/react-query';
import { createContext, type ReactNode, useContext } from 'react';
import { SESSION_KEY, type SessionCoordinator } from './coordinator';
import type { Session } from './session';

const SessionContext = createContext<SessionCoordinator | undefined>(undefined);

export function SessionProvider({
  coordinator,
  children,
}: {
  coordinator: SessionCoordinator;
  children: ReactNode;
}) {
  return <SessionContext value={coordinator}>{children}</SessionContext>;
}

export function useCoordinator(): SessionCoordinator {
  const coordinator = useContext(SessionContext);
  if (!coordinator) throw new Error('SessionProvider is missing');
  return coordinator;
}

/** The present state. Asks the server at the first use, when the tab becomes active and when the network is back. */
export function useSession(): Session | { status: 'initializing' } {
  const coordinator = useCoordinator();
  const { data } = useQuery({
    queryKey: SESSION_KEY,
    // Through the lock like everything else.
    queryFn: () => coordinator.refresh(),
    staleTime: Infinity,
    gcTime: Infinity,
    refetchOnWindowFocus: 'always',
    refetchOnReconnect: 'always',
    retry: false,
    // Without this, the first check would wait silently while the browser believes it is offline.
    networkMode: 'always',
  });
  return data ?? { status: 'initializing' };
}
