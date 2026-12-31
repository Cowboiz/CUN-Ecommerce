import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { StrictMode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';
import { startBrowser } from '../../test/browser';
import {
  type FakeBackend,
  gate,
  LostAnswer,
  NEW_PASSWORD,
  OTHER_RESET_TOKEN,
  PASSWORD,
  problem,
  RESET_TOKEN,
} from '../../test/fakeBackend';
import { renderApp } from '../../test/render';
import { resetToken } from '../features/auth/lib/resetLink';

const API = '/api/v1/auth';
const EMAIL = 'an@example.test';

let backend: FakeBackend;
beforeEach(() => {
  ({ backend } = startBrowser());
  window.history.replaceState(null, '', '/');
});

const heading = (name: string) => screen.findByRole('heading', { level: 1, name });
const button = (name: string | RegExp) => screen.getByRole('button', { name });
const email = () => screen.getByLabelText('Email');
const password = (label = 'Mật khẩu') => screen.getByLabelText(label);
const posts = () => backend.log.filter((line) => line.startsWith('POST'));

type User = ReturnType<typeof renderApp>['user'];

async function fillLogin(user: User, address = EMAIL, secret = PASSWORD) {
  await user.type(await screen.findByLabelText('Email'), address);
  await user.type(password(), `${secret}{Enter}`);
}

async function loggedIn(address = '/account/profile') {
  const app = renderApp('/login');
  await fillLogin(app.user);
  await heading('Hồ sơ');
  if (address !== '/account/profile') await app.router.navigate(address);
  return app;
}

async function logOut(user: User) {
  await user.click(button(/^Tài khoản: /));
  await user.click(button('Đăng xuất'));
}

/** No text of the server, no password and no token may be visible. */
function expectNothingRaw() {
  expect(document.body).not.toHaveTextContent(/raw-|undefined|\[object/);
  for (const secret of [PASSWORD, NEW_PASSWORD, RESET_TOKEN]) {
    expect(document.body).not.toHaveTextContent(secret);
  }
}

describe('login', () => {
  it('leads to the page that was asked for', async () => {
    const { router, user } = renderApp('/account/addresses?page=2');

    await heading('Đăng nhập');
    expect(router.state.location.search).toBe('?next=%2Faccount%2Faddresses%3Fpage%3D2');
    await fillLogin(user);

    await heading('Địa chỉ');
    expect(router.state.location.pathname + router.state.location.search).toBe(
      '/account/addresses?page=2',
    );
    expect(button('Tài khoản: An')).toBeVisible();
  });

  it('never leads to another site', async () => {
    const { router, user } = renderApp('/login?next=//evil.example/x');

    await fillLogin(user);

    await heading('Hồ sơ');
    expect(router.state.location.pathname).toBe('/account/profile');
  });

  it('sends nothing before the fields can be right, and leads to the first wrong one', async () => {
    const { user } = renderApp('/login');
    await heading('Đăng nhập');

    await user.click(button('Đăng nhập'));

    expect(email()).toHaveFocus();
    expect(email()).toBeInvalid();
    expect(email()).toHaveAccessibleDescription('Hãy nhập email.');
    expect(password()).toHaveAccessibleDescription('Hãy nhập mật khẩu.');
    expect(posts()).toEqual([]);
  });

  it('accepts a short password, because old ones may be short', async () => {
    backend.addAccount('cu@example.test', 'Cũ', 'short');
    const { user } = renderApp('/login');

    await fillLogin(user, '  CU@example.test ', 'short');

    await heading('Hồ sơ');
  });

  it('does not say which of both was wrong, and empties only the password', async () => {
    const { user } = renderApp('/login');

    await fillLogin(user, EMAIL, 'wrong password here');
    const known = (await screen.findByRole('alert')).textContent;
    expect(email()).toHaveValue(EMAIL);
    expect(password()).toHaveValue('');
    expect(password()).toHaveFocus();

    await user.clear(email());
    await fillLogin(user, 'nobody@example.test', 'wrong password here');
    await waitFor(() => {
      expect(posts()).toHaveLength(2);
    });
    expect((await screen.findByRole('alert')).textContent).toBe(known);
    expect(known).toContain('Email hoặc mật khẩu không đúng.');
    expectNothingRaw();
  });

  it.each([
    ['ACCOUNT_LOCKED', 403, {}, 'Tài khoản đang bị khoá.'],
    ['RATE_LIMITED', 429, { 'Retry-After': '750' }, 'Hãy thử lại sau 13 phút.'],
    ['RATE_LIMITED', 429, { 'Retry-After': 'soon' }, 'Hãy thử lại sau ít phút.'],
    ['INTERNAL_ERROR', 500, {}, 'Mã yêu cầu: test-request-1'],
    ['SOMETHING_NEW', 418, {}, 'Có lỗi xảy ra'],
    ['UNSUPPORTED_MEDIA_TYPE', 415, {}, 'Có lỗi xảy ra'],
    ['VALIDATION_FAILED', 400, {}, 'Có lỗi xảy ra'],
  ])('explains %s (%i, %o) in our own words', async (code, status, headers, text) => {
    const { user } = renderApp('/login');
    await heading('Đăng nhập');
    const answer = problem(status, code);
    backend.beforeNext(`${API}/login`, () => ({
      ...answer,
      headers: { ...answer.headers, ...headers },
    }));

    await fillLogin(user);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(text);
    expect(alert).toHaveFocus();
    expect(posts()).toHaveLength(1);
    expectNothingRaw();
  });

  it('sends once, however often the button is pressed', async () => {
    const { user } = renderApp('/login');
    const slow = gate();
    await user.type(await screen.findByLabelText('Email'), EMAIL);
    await user.type(password(), PASSWORD);
    backend.afterNext(`${API}/login`, slow.step);

    await user.dblClick(button('Đăng nhập'));
    await slow.arrived;
    const busy = button('Đang đăng nhập…');
    expect(busy).toHaveAttribute('aria-disabled', 'true');
    await user.click(busy);
    await user.type(password(), '{Enter}');
    slow.open();

    await heading('Hồ sơ');
    expect(posts()).toHaveLength(1);
  });

  it('shows and hides the password without sending the form', async () => {
    const { user } = renderApp('/login');
    await user.type(await screen.findByLabelText('Mật khẩu'), 'visible');

    await user.click(button('Hiện mật khẩu'));
    expect(password()).toHaveAttribute('type', 'text');
    await user.click(button('Ẩn mật khẩu'));
    expect(password()).toHaveAttribute('type', 'password');
    expect(password()).toHaveValue('visible');
    expect(posts()).toEqual([]);
  });

  it('has the names that password managers look for', async () => {
    renderApp('/login');
    await heading('Đăng nhập');

    expect(email()).toHaveAttribute('autocomplete', 'username');
    expect(email()).toHaveAttribute('type', 'email');
    expect(password()).toHaveAttribute('autocomplete', 'current-password');
  });
});

describe('registration', () => {
  async function fill(user: User, address: string, secret = PASSWORD) {
    await user.type(await screen.findByLabelText('Tên hiển thị'), ' Chi ');
    await user.type(email(), address);
    await user.type(password(), `${secret}{Enter}`);
  }

  it('creates the account and logs in', async () => {
    const { user, router } = renderApp('/register?next=/account/addresses');

    await fill(user, 'chi@example.test');

    await heading('Địa chỉ');
    expect(button('Tài khoản: Chi')).toBeVisible();
    expect(router.state.location.pathname).toBe('/account/addresses');
    expect(posts()).toEqual([`POST ${API}/register guest`, `POST ${API}/login guest`]);
  });

  it('counts the password while it is corrected', async () => {
    const { user } = renderApp('/register');
    await user.type(await screen.findByLabelText('Mật khẩu'), 'mười ký tự');
    expect(password()).toBeValid();
    await user.tab();

    await waitFor(() => {
      expect(password()).toHaveAccessibleDescription(/Ít nhất 15 ký tự.*Cần thêm 5 ký tự\./);
    });
    await user.type(password(), '12345');
    await waitFor(() => {
      expect(password()).toBeValid();
    });
    expect(posts()).toEqual([]);
  });

  it('shows a taken address at the field, with the way to the login', async () => {
    const { user } = renderApp('/register?next=/account/addresses');

    await fill(user, EMAIL);

    await waitFor(() => {
      expect(email()).toHaveAccessibleDescription('Email này đã có tài khoản.');
    });
    expect(email()).toHaveFocus();
    for (const link of screen.getAllByRole('link', { name: 'Đăng nhập' })) {
      expect(link).toHaveAttribute('href', '/login?next=%2Faccount%2Faddresses');
    }
    expect(posts()).toHaveLength(1);
  });

  it('shows at the password that the server finds it too easy', async () => {
    const { user } = renderApp('/register');
    await heading('Tạo tài khoản');
    backend.beforeNext(`${API}/register`, () =>
      problem(400, 'VALIDATION_FAILED', {
        errors: [{ field: 'password', message: 'raw-message' }],
      }),
    );

    await fill(user, 'chi@example.test', 'aaaaaaaaaaaaaaa');

    await waitFor(() => {
      expect(password()).toHaveAccessibleDescription(/quá dễ đoán/);
    });
    expect(password()).toHaveFocus();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expectNothingRaw();
  });

  it('says that the account exists when only the login fails, and does not keep the password', async () => {
    const { user, router } = renderApp('/register');
    await heading('Tạo tài khoản');
    backend.beforeNext(`${API}/login`, () => problem(500, 'INTERNAL_ERROR'));

    await fill(user, 'chi@example.test');

    await heading('Đăng nhập');
    expect(screen.getByRole('status')).toHaveTextContent('Đã tạo tài khoản');
    expect(email()).toHaveValue('chi@example.test');
    expect(password()).toHaveValue('');
    expect(router.state.location.state).toBeNull();
    expect(posts()).toHaveLength(2);
  });

  it('does not lead away from a page that was opened meanwhile', async () => {
    const { user, router, coordinator } = renderApp('/register');
    await heading('Tạo tài khoản');
    const slow = gate();
    backend.beforeNext(`${API}/login`, async () => {
      await slow.step();
      return problem(500, 'INTERNAL_ERROR');
    });
    await fill(user, 'chi@example.test');
    await slow.arrived;
    await act(() => router.navigate('/forgot-password'));

    slow.open();
    await act(async () => {
      await coordinator.refresh();
      await new Promise((done) => setTimeout(done, 20));
    });

    expect(router.state.location.pathname).toBe('/forgot-password');
  });

  it('does not repeat a registration without an answer, and says that it is unclear', async () => {
    const { user } = renderApp('/register');
    await heading('Tạo tài khoản');
    backend.afterNext(`${API}/register`, () => {
      throw new LostAnswer();
    });

    await fill(user, 'chi@example.test');

    expect(await screen.findByRole('alert')).toHaveTextContent(/Chưa rõ tài khoản đã được tạo/);
    expect(posts()).toHaveLength(1);
  });
});

describe('forgotten password', () => {
  it.each([EMAIL, 'nobody@example.test'])('answers the same for %s', async (address) => {
    const { user } = renderApp('/forgot-password');

    await user.type(await screen.findByLabelText('Email'), `${address}{Enter}`);

    expect(await heading('Hãy kiểm tra email')).toHaveFocus();
    expect(screen.getByRole('status')).toHaveTextContent(
      `Đã nhận yêu cầuNếu ${address} có tài khoản, liên kết sẽ đến trong vài phút và dùng được trong 30 phút.`,
    );
    await user.click(button('Gửi lại hoặc dùng email khác'));
    expect(await heading('Quên mật khẩu')).toHaveFocus();
    expect(email()).toHaveValue('');
  });

  it('shows how long to wait', async () => {
    const { user } = renderApp('/forgot-password');
    const answer = problem(429, 'RATE_LIMITED');
    backend.beforeNext(`${API}/password-reset-requests`, () => ({
      ...answer,
      headers: { ...answer.headers, 'Retry-After': '6' },
    }));

    await user.type(await screen.findByLabelText('Email'), `${EMAIL}{Enter}`);

    expect(await screen.findByRole('alert')).toHaveTextContent('Hãy thử lại sau 1 phút.');
  });
});

describe('reset', () => {
  /** As the browser does it when the link of the email is opened. */
  function openLink(hash = `#token=${RESET_TOKEN}`, query = '') {
    window.history.pushState(null, '', `/reset-password${query}${hash}`);
    window.dispatchEvent(new PopStateEvent('popstate'));
    return renderApp('/reset-password');
  }

  const submit = (user: User) => user.type(password('Mật khẩu mới'), `${NEW_PASSWORD}{Enter}`);

  it('takes the token out of the address, sets the password and leads to the login', async () => {
    const entries = window.history.length;
    const { user, router } = openLink();

    expect(window.location.hash).toBe('');
    expect(window.history.length).toBe(entries + 1);
    await heading('Đặt mật khẩu mới');
    expectNothingRaw();
    await submit(user);

    await heading('Đăng nhập');
    expect(screen.getByRole('status')).toHaveTextContent('Đã đổi mật khẩu');
    expect(resetToken()).toBeUndefined();
    expect(JSON.stringify(router.state)).not.toContain(RESET_TOKEN);
    await fillLogin(user, 'binh@example.test', NEW_PASSWORD);
    await heading('Hồ sơ');
  });

  it('stores nothing', async () => {
    const write = vi.spyOn(Storage.prototype, 'setItem');
    const { user } = openLink();
    await submit(user);
    await heading('Đăng nhập');
    await fillLogin(user, 'binh@example.test', NEW_PASSWORD);
    await heading('Hồ sơ');

    expect(write).not.toHaveBeenCalled();
    expect([localStorage.length, sessionStorage.length]).toEqual([0, 0]);
  });

  it.each([
    ['no token', '', ''],
    ['a token that is too short', '#token=abc', ''],
    ['other characters', `#token=${'<'.repeat(43)}`, ''],
    ['a token in the query, where servers would log it', '', `?token=${RESET_TOKEN}`],
  ])('asks for a new link with %s', async (_, hash, query) => {
    const { user } = openLink(hash, query);

    await heading('Liên kết không còn dùng được');
    expect(window.location.hash).toBe('');
    expect(posts()).toEqual([]);
    await user.click(button('Gửi liên kết mới'));
    await heading('Quên mật khẩu');
  });

  it('says it when the server refuses the link, and forgets it', async () => {
    const { user } = openLink();
    backend.beforeNext(`${API}/password-resets`, () => problem(400, 'RESET_LINK_INVALID'));

    await heading('Đặt mật khẩu mới');
    await submit(user);

    expect(await heading('Liên kết không còn dùng được')).toHaveFocus();
    expect(resetToken()).toBeUndefined();
  });

  it('keeps the link when no answer arrives, so that it can be tried again', async () => {
    const { user } = openLink();
    await heading('Đặt mật khẩu mới');
    backend.beforeNext(`${API}/password-resets`, () => {
      throw new LostAnswer();
    });

    await submit(user);
    expect(await screen.findByRole('alert')).toHaveTextContent(/Chưa rõ mật khẩu đã được đổi/);
    await user.click(button('Đặt mật khẩu'));

    await heading('Đăng nhập');
  });

  it('forgets the link when the page is left', async () => {
    openLink();
    await heading('Đặt mật khẩu mới');
    // The real router of the application listens; this one has the same rule in router.tsx.
    const { router } = await import('./router');
    await router.navigate('/login');

    expect(resetToken()).toBeUndefined();
  });

  /** As in the same tab: only the address changes, and the page is not loaded again. */
  function openOtherLink() {
    act(() => {
      window.history.pushState(null, '', `/reset-password#token=${OTHER_RESET_TOKEN}`);
      window.dispatchEvent(new PopStateEvent('popstate'));
    });
  }

  /** The request with the first link waits in the backend. */
  async function firstLinkIsPending(answer?: ReturnType<typeof problem>) {
    const app = openLink();
    const slow = gate();
    backend.beforeNext(`${API}/password-resets`, async () => {
      await slow.step();
      return answer;
    });
    await heading('Đặt mật khẩu mới');
    await submit(app.user);
    await slow.arrived;
    const finish = async () => {
      slow.open();
      // It has ended when the lock is free again and what follows has run.
      await act(async () => {
        await app.coordinator.refresh();
        await new Promise((done) => setTimeout(done, 20));
      });
    };
    return { ...app, finish };
  }

  it.each([
    ['succeeds', undefined],
    ['is refused as invalid', problem(400, 'RESET_LINK_INVALID')],
    ['fails', problem(500, 'INTERNAL_ERROR')],
  ])('a second link is not disturbed when the request of the first one %s', async (_, answer) => {
    const { user, router, finish } = await firstLinkIsPending(answer);
    openOtherLink();
    await waitFor(() => {
      expect(password('Mật khẩu mới')).toHaveValue('');
    });
    await user.type(password('Mật khẩu mới'), 'typed for the second');

    await finish();

    expect(router.state.location.pathname).toBe('/reset-password');
    expect(password('Mật khẩu mới')).toHaveValue('typed for the second');
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(resetToken()).toBe(OTHER_RESET_TOKEN);
    await user.clear(password('Mật khẩu mới'));
    await submit(user);
    await heading('Đăng nhập');
    expect(backend.accounts.get(EMAIL)?.password).toBe(NEW_PASSWORD);
  });

  it('an old form never sends the token of a newer link', async () => {
    const tokens: unknown[] = [];
    const note = (request: { body: unknown }) => {
      tokens.push((request.body as { token: unknown }).token);
      return undefined;
    };
    const { user, coordinator } = openLink();
    await heading('Đặt mật khẩu mới');
    backend.beforeNext(`${API}/password-resets`, note);
    // The form is sent, but its request waits until this check of the session has ended.
    const slow = gate();
    backend.beforeNext(`${API}/me`, async () => {
      await slow.step();
      return undefined;
    });
    const check = coordinator.refresh();
    await slow.arrived;
    await user.type(password('Mật khẩu mới'), NEW_PASSWORD);
    // Validation is asynchronous, so the link changes between the click and the callback of the form.
    fireEvent.submit(screen.getByRole('button', { name: 'Đặt mật khẩu' }));
    openOtherLink();
    slow.open();
    await act(() => check);

    await waitFor(() => {
      expect(tokens).toEqual([RESET_TOKEN]);
    });
    expect(resetToken()).toBe(OTHER_RESET_TOKEN);
  });

  it('a result that arrives after the page was left changes nothing there', async () => {
    const { router, finish } = await firstLinkIsPending();
    const { router: real } = await import('./router');
    await act(async () => {
      await real.navigate('/forgot-password');
      await router.navigate('/forgot-password');
    });
    await heading('Quên mật khẩu');

    await finish();

    expect(router.state.location.pathname).toBe('/forgot-password');
    expect(resetToken()).toBeUndefined();
  });

  it('says who is logged in, when that is another account', async () => {
    const first = await loggedIn();
    window.history.pushState(null, '', `/reset-password#token=${RESET_TOKEN}`);
    window.dispatchEvent(new PopStateEvent('popstate'));
    await first.router.navigate('/reset-password');

    await heading('Đặt mật khẩu mới');
    await submit(first.user);

    await heading('Đã đổi mật khẩu');
    expect(screen.getByRole('status')).toHaveTextContent(EMAIL);
    expect(first.coordinator.present?.status).toBe('authenticated');
  });

  it('works when React runs everything twice, as in development', async () => {
    window.history.pushState(null, '', `/reset-password#token=${RESET_TOKEN}`);
    window.dispatchEvent(new PopStateEvent('popstate'));
    renderApp('/reset-password', StrictMode);

    await heading('Đặt mật khẩu mới');
  });
});

describe('pages of an account', () => {
  it('show a placeholder until the session is known, and never the login page', async () => {
    const slow = gate();
    backend.afterNext(`${API}/me`, slow.step);
    renderApp('/account/profile');

    expect(screen.getByRole('status')).toHaveTextContent('Đang tải');
    await slow.arrived;
    expect(screen.queryByRole('heading')).not.toBeInTheDocument();
    slow.open();
    await heading('Đăng nhập');
  });

  it('say that the server cannot be reached instead of asking for a login', async () => {
    backend.beforeNext(`${API}/me`, () => problem(503, 'UNAVAILABLE'));
    const { user } = renderApp('/account/profile');

    await heading('Không kết nối được');
    expect(screen.queryByLabelText('Email')).not.toBeInTheDocument();
    await user.click(button('Kiểm tra lại'));
    await heading('Đăng nhập');
  });

  it('are left after the logout', async () => {
    const { user, queryClient } = await loggedIn();
    queryClient.setQueryData(['addresses'], 'private');

    await logOut(user);

    await heading('Đăng nhập');
    expect(queryClient.getQueryData(['addresses'])).toBeUndefined();
    expect(document.body).not.toHaveTextContent(EMAIL);
  });

  it('do not claim a logout that nobody has confirmed', async () => {
    const { user } = await loggedIn();
    backend.beforeNext(`${API}/logout`, () => {
      throw new LostAnswer();
    });
    backend.beforeNext(`${API}/me`, () => {
      throw new LostAnswer();
    });

    await logOut(user);

    await heading('Chưa xác nhận được đăng xuất');
    expect(document.body).not.toHaveTextContent(EMAIL);
    await user.click(button('Kiểm tra lại'));
    await heading('Hồ sơ');
  });

  it('accept that the session had already ended', async () => {
    const { user } = await loggedIn();
    backend.endSessionsOf(EMAIL);

    await logOut(user);

    await heading('Đăng nhập');
  });

  it('explain a browser without protection between tabs', async () => {
    Object.defineProperty(navigator, 'locks', { value: undefined, configurable: true });
    renderApp('/login');

    const alert = await screen.findByRole('alert');
    expect(within(alert).getByText('Trình duyệt chưa hỗ trợ')).toBeVisible();
    expect(screen.queryByLabelText('Email')).not.toBeInTheDocument();
    expect(backend.log).toEqual([]);
  });
});
