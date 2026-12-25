import { screen, waitFor } from '@testing-library/react';
import { HttpResponse } from 'msw';
import { expect, it } from 'vitest';
import { renderWithQueries } from '../../../../test/render';
import { answer, backendAnswers, down, REQUEST_ID, up, type Answer } from '../../../../test/server';
import { StatusPage } from './StatusPage';

const SECRET = 'sensitive-value';
const UP = 'Backend đang hoạt động';
const DOWN = 'Backend chưa sẵn sàng';
const UNREACHABLE = 'Không kết nối được backend';
const UNEXPECTED = 'Phản hồi không như mong đợi';

const retryButton = () => screen.findByRole('button', { name: 'Kiểm tra lại' });

/** Waits for the end of the check, then compares, so that a passing "loading" text cannot hide the result. */
async function expectStatus(title: string) {
  await retryButton();
  expect(screen.getByRole('status')).toHaveTextContent(title);
}

it('shows the loading state until the answer arrives', async () => {
  let send = () => {};
  const held = new Promise<void>((resolve) => {
    send = resolve;
  });
  backendAnswers(async () => {
    await held;
    return up();
  });
  renderWithQueries(<StatusPage />);

  expect(screen.getByRole('status')).toHaveTextContent('Đang kiểm tra backend…');
  expect(screen.getByRole('button', { name: 'Đang kiểm tra…' })).toHaveAttribute(
    'aria-disabled',
    'true',
  );

  send();
  await expectStatus(UP);
});

it.each<[string, Answer, string]>([
  ['200 and UP', { status: 200, body: { status: 'UP' } }, UP],
  ['503 and DOWN', { status: 503, body: { status: 'DOWN' } }, DOWN],
  ['200 but DOWN', { status: 200, body: { status: 'DOWN' } }, UNEXPECTED],
  ['503 but UP', { status: 503, body: { status: 'UP' } }, UNEXPECTED],
  ['201 and UP', { status: 201, body: { status: 'UP' } }, UNEXPECTED],
  ['500 and UP', { status: 500, body: { status: 'UP' } }, UNEXPECTED],
  ['an unknown status', { status: 200, body: { status: SECRET } }, UNEXPECTED],
  [
    'UP sent as HTML',
    { status: 200, contentType: 'text/html', body: { status: 'UP' } },
    UNEXPECTED,
  ],
  ['HTML', { status: 200, contentType: 'text/html', body: `<p>${SECRET}</p>` }, UNEXPECTED],
])('understands %s', async (_, sent, title) => {
  backendAnswers(() => answer(sent));
  renderWithQueries(<StatusPage />);

  await expectStatus(title);

  expect(screen.getByText(REQUEST_ID)).toBeVisible();
  expect(document.body).not.toHaveTextContent(SECRET);
});

it('trusts a complete answer without a request ID, and says that there is none', async () => {
  backendAnswers(() => answer({ status: 503, requestId: null, body: { status: 'DOWN' } }));
  renderWithQueries(<StatusPage />);

  await expectStatus(DOWN);

  expect(screen.getByText('Mã yêu cầu:').parentElement).toHaveTextContent('Mã yêu cầu: —');
});

it('shows an error of the backend without its text', async () => {
  const body = {
    type: 'about:blank',
    title: SECRET,
    status: 500,
    detail: SECRET,
    instance: '/api/actuator/health',
    code: 'INTERNAL_ERROR',
    requestId: REQUEST_ID,
  };
  backendAnswers(() => answer({ status: 500, contentType: 'application/problem+json', body }));
  renderWithQueries(<StatusPage />);

  await expectStatus(UNEXPECTED);

  expect(screen.getByText(REQUEST_ID)).toBeVisible();
  expect(document.body).not.toHaveTextContent(SECRET);
});

it('does not show an old request ID for a new failure, and recovers', async () => {
  backendAnswers(() => up());
  const user = renderWithQueries(<StatusPage />);
  await expectStatus(UP);
  expect(screen.getByText(REQUEST_ID)).toBeVisible();

  backendAnswers(() => HttpResponse.error());
  await user.click(await retryButton());
  await waitFor(() => {
    expect(screen.getByRole('status')).toHaveTextContent(UNREACHABLE);
  });
  expect(screen.queryByText(REQUEST_ID)).not.toBeInTheDocument();

  backendAnswers(() => answer({ status: 200, requestId: 'second-id-2', body: { status: 'UP' } }));
  await user.click(await retryButton());
  await waitFor(() => {
    expect(screen.getByRole('status')).toHaveTextContent(UP);
  });
  expect(screen.getByText('second-id-2')).toBeVisible();
});

it('sends one request for each check, also after impatient clicks', async () => {
  let requests = 0;
  let send = () => {};
  backendAnswers(async () => {
    requests += 1;
    if (requests === 2) {
      await new Promise<void>((resolve) => {
        send = resolve;
      });
    }
    return down();
  });
  const user = renderWithQueries(<StatusPage />);
  await user.click(await retryButton());

  const busy = await screen.findByRole('button', { name: 'Đang kiểm tra…' });
  await user.click(busy);
  await user.click(busy);
  await waitFor(() => {
    expect(requests).toBe(2);
  });
  send();

  await expectStatus(DOWN);
  expect(requests).toBe(2);
});
