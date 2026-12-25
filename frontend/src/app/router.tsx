import { createBrowserRouter, Navigate, Outlet, type RouteObject } from 'react-router';
import { StatusPage } from '../features/status/pages/StatusPage';
import { PageLayout } from './layouts/PageLayout';
import { ErrorPage } from './pages/ErrorPage';
import { NotFoundPage } from './pages/NotFoundPage';

// Storefront, /seller/* and /admin/* become sibling groups, each with its own layout.
export const routes: RouteObject[] = [
  {
    element: (
      <PageLayout>
        <Outlet />
      </PageLayout>
    ),
    errorElement: (
      <PageLayout>
        <ErrorPage />
      </PageLayout>
    ),
    children: [
      // Until the home page exists (M3).
      { path: '/', element: <Navigate to="/status" replace /> },
      { path: '/status', element: <StatusPage /> },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
];

export const router = createBrowserRouter(routes);
