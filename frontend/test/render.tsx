import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { type ComponentType, Fragment, type ReactNode } from 'react';
import { createMemoryRouter } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { routes } from '../src/app/router';
import { SessionCoordinator } from '../src/shared/session/coordinator';
import { SessionProvider } from '../src/shared/session/SessionProvider';

/** Renders with an own query cache, so no test sees the data of another one. */
export function renderWithQueries(children: ReactNode, queryClient = new QueryClient()) {
  render(<QueryClientProvider client={queryClient}>{children}</QueryClientProvider>);
  return userEvent.setup();
}

/** The whole application at an address, with an own session as in a new tab. */
export function renderApp(
  address: string,
  Wrapper: ComponentType<{ children: ReactNode }> | typeof Fragment = Fragment,
) {
  const queryClient = new QueryClient();
  const coordinator = new SessionCoordinator(queryClient);
  const router = createMemoryRouter(routes, { initialEntries: [address] });
  const user = renderWithQueries(
    <Wrapper>
      <SessionProvider coordinator={coordinator}>
        <RouterProvider router={router} />
      </SessionProvider>
    </Wrapper>,
    queryClient,
  );
  return { router, user, coordinator, queryClient };
}
