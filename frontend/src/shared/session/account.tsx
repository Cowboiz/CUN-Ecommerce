import { useQuery, useQueryClient } from '@tanstack/react-query';
import { createContext, type ReactNode, useContext, useSyncExternalStore } from 'react';
import type { User } from '../api/generated/types.gen';
import type { SessionCoordinator } from './coordinator';
import { useCoordinator } from './SessionProvider';

const AccountContext = createContext<User | undefined>(undefined);

/** Around the pages of one account. The guard gives it a new "key" for another account, so no page changes its owner. */
export function AccountProvider({ user, children }: { user: User; children: ReactNode }) {
  return <AccountContext value={user}>{children}</AccountContext>;
}

/**
 * The user of this page and the ways to their data. Everything is bound to the account for which the page was drawn: if somebody
 * else is logged in by now, nothing is sent.
 */
export function useAccount() {
  const user = useContext(AccountContext);
  const coordinator = useCoordinator();
  if (!user) throw new Error('AccountProvider is missing');
  const account = user.id;
  return {
    user,
    change: <T,>(
      work: Parameters<typeof coordinator.change<T>>[0],
      options: Omit<NonNullable<Parameters<SessionCoordinator['change']>[1]>, 'account'> = {},
    ) => coordinator.change(work, { ...options, account }),
    send: <T,>(
      request: (csrfToken: string) => Promise<T>,
      options: Omit<NonNullable<Parameters<SessionCoordinator['send']>[1]>, 'account'> = {},
    ) => coordinator.send(request, { ...options, account }),
    read: <T,>(request: () => Promise<T>) => coordinator.read(request, { account }),
  };
}

const keyOf = (name: string) => ['account', name] as const;

/**
 * Data of the user from the server, with the rules of docs/ARCHITECTURE.md, section 6. The number of the session belongs to the
 * key: after a new session of the same account the old data is gone, and an open page reads it again by itself.
 */
export function useAccountQuery<T>(name: string, request: () => Promise<T>) {
  const { read } = useAccount();
  const coordinator = useCoordinator();
  const number = useSyncExternalStore(coordinator.subscribe, () => coordinator.number);
  return useQuery({
    queryKey: [...keyOf(name), number],
    queryFn: () => read(request),
    // The page shows the failure at once and has a button for another try.
    retry: false,
    networkMode: 'always',
  });
}

/** After a change: throws the data away. Open pages read it again, all others when they are opened. */
export function useForgetData(name: string) {
  const queries = useQueryClient();
  return () => {
    void queries.resetQueries({ queryKey: keyOf(name) });
  };
}
