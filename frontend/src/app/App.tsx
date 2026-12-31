import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { RouterProvider } from 'react-router/dom';
import { SessionCoordinator } from '../shared/session/coordinator';
import { SessionProvider } from '../shared/session/SessionProvider';
import { router } from './router';

const queryClient = new QueryClient();
const coordinator = new SessionCoordinator(queryClient);

export function App() {
  return (
    <QueryClientProvider client={queryClient}>
      <SessionProvider coordinator={coordinator}>
        <RouterProvider router={router} />
      </SessionProvider>
    </QueryClientProvider>
  );
}
