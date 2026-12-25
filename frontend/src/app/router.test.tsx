import { screen } from '@testing-library/react';
import { createMemoryRouter, type RouteObject } from 'react-router';
import { RouterProvider } from 'react-router/dom';
import { expect, it, vi } from 'vitest';
import { renderWithQueries } from '../../test/render';
import { backendAnswers, up } from '../../test/server';
import { routes } from './router';

function open(address: string, tree = routes) {
  const router = createMemoryRouter(tree, { initialEntries: [address] });
  const user = renderWithQueries(<RouterProvider router={router} />);
  return { router, user };
}

it.each(['/', '/status'])('%s shows the status page', async (address) => {
  backendAnswers(() => up());
  const { router } = open(address);

  expect(await screen.findByRole('heading', { name: 'Trạng thái hệ thống' })).toBeVisible();
  expect(await screen.findByText('Backend đang hoạt động')).toBeVisible();
  expect(router.state.location.pathname).toBe('/status');
  expect(document.title).toBe('Trạng thái hệ thống · CUN');
});

it('shows a way back for an unknown address', async () => {
  backendAnswers(() => up());
  const { router, user } = open('/khong/co/trang');

  expect(screen.getByRole('heading', { name: 'Không tìm thấy trang' })).toBeVisible();
  await user.click(screen.getByRole('link', { name: 'Về trang chủ' }));

  expect(await screen.findByText('Backend đang hoạt động')).toBeVisible();
  expect(router.state.location.pathname).toBe('/status');
});

it('shows a page without the cause when rendering fails', async () => {
  vi.spyOn(console, 'error').mockImplementation(() => {});
  function Broken(): never {
    throw new Error('sensitive-value');
  }
  // The real layout and error page around a page that fails.
  open(
    '/broken',
    routes.map((route): RouteObject => ({
      element: route.element,
      errorElement: route.errorElement,
      children: [{ path: '/broken', element: <Broken /> }],
    })),
  );

  expect(await screen.findByRole('heading', { name: 'Đã xảy ra lỗi' })).toBeVisible();
  expect(screen.getByRole('link', { name: 'Về trang chủ' })).toHaveAttribute('href', '/');
  expect(document.body).not.toHaveTextContent('sensitive-value');
});
