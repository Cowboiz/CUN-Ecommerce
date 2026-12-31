import { createBrowserRouter, Navigate, Outlet, type RouteObject } from 'react-router';
import { GuestOnly, RequireLogin } from '../features/auth/components/guards';
import { AccountPage } from '../features/auth/pages/AccountPage';
import { ForgotPasswordPage } from '../features/auth/pages/ForgotPasswordPage';
import { LoginPage } from '../features/auth/pages/LoginPage';
import { RegisterPage } from '../features/auth/pages/RegisterPage';
import { ResetPasswordPage } from '../features/auth/pages/ResetPasswordPage';
import {
  forgetResetToken,
  isResetPage,
  RESET_PAGE,
  watchResetLink,
} from '../features/auth/lib/resetLink';
import { StatusPage } from '../features/status/pages/StatusPage';
import { AuthLayout } from './layouts/AuthLayout';
import { PageLayout } from './layouts/PageLayout';
import { ErrorPage } from './pages/ErrorPage';
import { NotFoundPage } from './pages/NotFoundPage';

const errorElement = (
  <PageLayout>
    <ErrorPage />
  </PageLayout>
);

// Storefront, /seller/* and /admin/* become sibling groups, each with its own layout.
export const routes: RouteObject[] = [
  {
    element: (
      <PageLayout>
        <Outlet />
      </PageLayout>
    ),
    errorElement,
    children: [
      // Until the home page exists (M3).
      { path: '/', element: <Navigate to="/status" replace /> },
      { path: '/status', element: <StatusPage /> },
      {
        element: <RequireLogin />,
        // Profile and addresses follow in M2-09.
        children: [{ path: '/account/*', element: <AccountPage /> }],
      },
      { path: '*', element: <NotFoundPage /> },
    ],
  },
  {
    element: <AuthLayout />,
    errorElement,
    children: [
      {
        element: <GuestOnly />,
        children: [
          { path: '/login', element: <LoginPage /> },
          { path: '/register', element: <RegisterPage /> },
        ],
      },
      { path: '/forgot-password', element: <ForgotPasswordPage /> },
      { path: RESET_PAGE, element: <ResetPasswordPage /> },
    ],
  },
];

// Before the router reads the address for the first time, so that the token of a reset link never becomes part of its state.
watchResetLink();
export const router = createBrowserRouter(routes);
router.subscribe(({ location }) => {
  if (!isResetPage(location.pathname)) forgetResetToken();
});
