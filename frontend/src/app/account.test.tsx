import { QueryClient } from '@tanstack/react-query';
import { act, fireEvent, screen, waitFor, within } from '@testing-library/react';
import { StrictMode } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { startBrowser } from '../../test/browser';
import {
  type FakeBackend,
  type FakeRequest,
  gate,
  LostAnswer,
  NEW_PASSWORD,
  PASSWORD,
  problem,
} from '../../test/fakeBackend';
import { renderApp } from '../../test/render';
import { login, logout } from '../features/auth/api/auth';
import { changePassword } from '../features/account/api/account';
import { SessionCoordinator } from '../shared/session/coordinator';

const AN = 'an@example.test';
const BINH = 'binh@example.test';
const ME = '/api/v1/me';
const AUTH_ME = '/api/v1/auth/me';
const PASSWORD_PATH = '/api/v1/me/password';
const ADDRESSES = '/api/v1/me/addresses';
const LIST = '/account/addresses';

let backend: FakeBackend;
let other: SessionCoordinator;

beforeEach(() => {
  ({ backend } = startBrowser());
  other = new SessionCoordinator(new QueryClient());
});
afterEach(() => {
  other.close();
  expect(backend.overlaps, 'requests about the session at the same time').toEqual([]);
});

const heading = (name: string) => screen.findByRole('heading', { level: 1, name });
const button = (name: string | RegExp) => screen.getByRole('button', { name });
const field = (label: string) => screen.getByLabelText(label);
const sent = (method: string, path = '') =>
  backend.log.filter((line) => line.startsWith(`${method} ${path}`));

/** The same browser, but another tab. */
const elsewhere = {
  logIn: (email: string, password = PASSWORD) =>
    other.change((send) => send(login({ email, password }))),
  logOut: async () => {
    await other.refresh();
    await other.change((send) => send(logout), { isLogout: true });
  },
  changePassword: async () => {
    await other.refresh();
    await other.change((send) =>
      send(changePassword({ currentPassword: PASSWORD, newPassword: NEW_PASSWORD })),
    );
  },
};

/** Opens a page as An, who is logged in already. */
async function open(address: string, name: string, Wrapper?: typeof StrictMode) {
  await elsewhere.logIn(AN);
  const app = renderApp(address, Wrapper);
  await heading(name);
  backend.log.length = 0;
  return app;
}

type User = ReturnType<typeof renderApp>['user'];

async function retype(user: User, label: string, text: string) {
  await user.clear(field(label));
  await user.type(field(label), text);
}

const settle = () => act(() => new Promise<void>((done) => setTimeout(done, 30)));

/** Everything that this browser keeps after the page is closed. */
const stored = () =>
  JSON.stringify([
    Object.entries(localStorage),
    Object.entries(sessionStorage),
    window.history.state,
  ]);

/** Text and typed values: what is in a field is no text of the page. */
const shown = () =>
  [
    document.body.textContent,
    ...Array.from(document.querySelectorAll('input'), ({ value }) => value),
  ].join('\n');

/** Everything in the memory of the queries, also of queries that no page uses. */
const cached = ({ queryClient }: ReturnType<typeof renderApp>) =>
  JSON.stringify(
    queryClient
      .getQueryCache()
      .getAll()
      .map(({ queryKey, state }) => [queryKey, state.data]),
  );

/** Looks at the page after every change of it, because a wrong state may be gone again at the end. */
function recordStates(isWrong: () => boolean) {
  const wrong: string[] = [];
  const observer = new MutationObserver(() => {
    if (isWrong()) wrong.push(shown());
  });
  observer.observe(document.body, { childList: true, subtree: true, characterData: true });
  return () => {
    observer.disconnect();
    return wrong;
  };
}

const isLoggedIn = (name: string) =>
  screen.queryByRole('button', { name: `Tài khoản: ${name}` }) !== null;

describe('profile', () => {
  const open_ = () => open('/account/profile', 'Hồ sơ');

  it('saves the name alone and shows it in the header and in the other tabs', async () => {
    const bodies: unknown[] = [];
    const { user, coordinator } = await open_();
    const number = coordinator.number;
    backend.beforeNext(ME, ({ body }) => void bodies.push(body));

    await retype(user, 'Tên hiển thị', '  An Nhiên ');
    await user.click(button('Lưu'));

    expect(await screen.findByRole('status')).toHaveTextContent('Đã lưu tên hiển thị');
    expect(screen.getByRole('status')).toHaveFocus();
    expect(bodies).toEqual([{ displayName: 'An Nhiên' }]);
    expect(await screen.findByRole('button', { name: 'Tài khoản: An Nhiên' })).toBeVisible();
    expect(field('Tên hiển thị')).toHaveValue('An Nhiên');
    expect(coordinator.number).toBe(number);
    await waitFor(() => {
      expect(other.present).toMatchObject({ user: { displayName: 'An Nhiên' } });
    });
  });

  it.each([
    ['fails', () => problem(500, 'INTERNAL_ERROR')],
    [
      'gets no answer',
      () => {
        throw new LostAnswer();
      },
    ],
  ])('says that the header is behind when GET /auth/me %s after the change', async (_, step) => {
    const { user } = await open_();
    // The other tab would ask too and take the prepared answer.
    other.close();
    backend.beforeNext(AUTH_ME, step);
    await retype(user, 'Tên hiển thị', 'An Nhiên');
    await user.click(button('Lưu'));

    const text = await screen.findByText('Đã lưu tên hiển thị');
    const alert = text.closest('[role]');
    expect(button('Tài khoản: An')).toBeVisible();
    expect(alert).toHaveTextContent(/phần đầu trang vẫn hiện tên cũ/);
    expect(backend.accounts.get(AN)?.user.displayName).toBe('An Nhiên');

    await user.click(button('Cập nhật phần đầu trang'));
    expect(await screen.findByRole('button', { name: 'Tài khoản: An Nhiên' })).toBeVisible();
    expect(screen.getByRole('status')).toHaveTextContent(/^Đã lưu tên hiển thị$/);
    expect(screen.getByRole('status')).toHaveFocus();
    // Only reading was repeated.
    expect(sent('PATCH')).toHaveLength(1);
  });

  it('says it again when the header is still behind, and stops by itself when it is not', async () => {
    const { user, coordinator } = await open_();
    other.close();
    backend.beforeNext(AUTH_ME, () => problem(500, 'INTERNAL_ERROR'));
    await retype(user, 'Tên hiển thị', 'An Nhiên');
    await user.click(button('Lưu'));
    await screen.findByText(/vẫn hiện tên cũ/);

    backend.beforeNext(AUTH_ME, () => problem(500, 'INTERNAL_ERROR'));
    await user.click(button('Cập nhật phần đầu trang'));
    await waitFor(() => {
      expect(screen.getByRole('alert')).toHaveFocus();
    });
    expect(screen.getByRole('alert')).toHaveTextContent(/vẫn hiện tên cũ/);

    await user.click(field('Tên hiển thị'));
    await act(() => coordinator.refresh());
    await waitFor(() => {
      expect(screen.queryByText(/vẫn hiện tên cũ/)).not.toBeInTheDocument();
    });
    expect(field('Tên hiển thị')).toHaveFocus();
    expect(sent('PATCH')).toHaveLength(1);
  });

  it('follows a new name from another tab, but not over what is being typed', async () => {
    const { user } = await open_();
    const rename = async (displayName: string) => {
      const account = backend.accounts.get(AN);
      if (account) account.user = { ...account.user, displayName };
      await act(async () => {
        await other.refresh();
        await other.send(() => Promise.resolve(), { changesUser: true });
      });
    };

    await rename('Từ tab khác');
    await waitFor(() => {
      expect(field('Tên hiển thị')).toHaveValue('Từ tab khác');
    });
    await retype(user, 'Tên hiển thị', 'đang gõ');
    await rename('Lần hai');
    expect(await screen.findByRole('button', { name: 'Tài khoản: Lần hai' })).toBeVisible();
    expect(field('Tên hiển thị')).toHaveValue('đang gõ');
  });

  it('checks the name before sending', async () => {
    const { user } = await open_();
    await retype(user, 'Tên hiển thị', '   ');
    await user.click(button('Lưu'));

    await waitFor(() => {
      expect(field('Tên hiển thị')).toHaveAccessibleDescription('Hãy nhập tên hiển thị.');
    });
    expect(field('Tên hiển thị')).toHaveFocus();
    expect(sent('PATCH')).toEqual([]);
  });

  it('shows the email with the reason why it cannot be changed', async () => {
    const { user } = await open_();
    expect(field('Email')).toHaveValue(AN);
    expect(field('Email')).toHaveAttribute('readonly');
    expect(field('Email')).toHaveAccessibleDescription('Chưa thể đổi email.');
    await user.type(field('Email'), 'x');
    expect(field('Email')).toHaveValue(AN);
  });

  it('does not repeat a lost change of the name, and says that it is unclear', async () => {
    const { user } = await open_();
    backend.afterNext(ME, () => {
      throw new LostAnswer();
    });
    await retype(user, 'Tên hiển thị', 'Mới');
    await user.click(button('Lưu'));

    expect(await screen.findByRole('alert')).toHaveTextContent(/Chưa rõ tên đã được lưu/);
    expect(sent('PATCH')).toHaveLength(1);
  });
});

describe('password', () => {
  async function submit(user: User, present = PASSWORD, next = NEW_PASSWORD) {
    await user.type(field('Mật khẩu hiện tại'), present);
    await user.type(field('Mật khẩu mới'), next);
    await user.click(button('Đổi mật khẩu'));
  }
  const open_ = () => open('/account/profile', 'Hồ sơ');

  it('is changed, and only a login that was proven counts as one', async () => {
    const { user, coordinator } = await open_();
    const number = coordinator.number;

    await submit(user);

    expect(await screen.findByText('Đã đổi mật khẩu')).toBeVisible();
    expect(field('Mật khẩu hiện tại')).toHaveValue('');
    expect(field('Mật khẩu mới')).toHaveValue('');
    expect(coordinator.number).toBeGreaterThan(number);
    expect(backend.accounts.get(AN)?.password).toBe(NEW_PASSWORD);
    // This tab, inside the same lock, and then the other one after its message.
    expect(backend.log.slice(0, 2)).toEqual([`PUT ${PASSWORD_PATH} an`, `GET ${AUTH_ME} an`]);
  });

  it('leads to the login with the truth when the session is lost', async () => {
    const { user, router } = await open_();
    backend.afterNext(PASSWORD_PATH, () => {
      backend.endSessionsOf(AN);
    });

    await submit(user);

    await heading('Đăng nhập');
    expect(screen.getByRole('status')).toHaveTextContent('Đã đổi mật khẩu');
    expect(router.state.location.pathname).toBe('/login');
    await user.type(field('Email'), AN);
    await user.type(field('Mật khẩu'), `${NEW_PASSWORD}{Enter}`);
    await heading('Hồ sơ');
  });

  it.each([
    ['fails', () => problem(500, 'INTERNAL_ERROR')],
    [
      'gets no answer',
      () => {
        throw new LostAnswer();
      },
    ],
  ])('hides everything private when GET /auth/me %s, but says it was changed', async (_, step) => {
    const { user } = await open_();
    backend.beforeNext(AUTH_ME, step);

    await submit(user);

    await heading('Không kết nối được');
    expect(screen.getByRole('status')).toHaveTextContent('Đã đổi mật khẩu');
    expect(document.body).not.toHaveTextContent(AN);
    expect(screen.queryByLabelText('Email')).not.toBeInTheDocument();
    expect(sent('PUT')).toHaveLength(1);
    await user.click(button('Kiểm tra lại'));
    await heading('Hồ sơ');
  });

  it('is unclear after a timeout: no claim and no second request', async () => {
    const { user } = await open_();
    // Before the backend has done anything, so the session is still the old one.
    backend.beforeNext(PASSWORD_PATH, () => {
      throw new LostAnswer();
    });

    await submit(user);

    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent(/Chưa rõ mật khẩu đã được đổi/);
    // What helps: looking at the login, then logging in again or the way for forgotten passwords.
    expect(alert).toHaveTextContent(/Đừng gửi lại/);
    expect(alert).toHaveTextContent(/đăng xuất rồi đăng nhập lại/);
    expect(alert).toHaveTextContent(/Quên mật khẩu/);
    // What is not true or not wanted: a conclusion from a refused password, and sending again.
    expect(alert).not.toHaveTextContent(/đã có hiệu lực|có thể thử lại|bị báo sai/);
    expect(screen.queryByText('Đã đổi mật khẩu')).not.toBeInTheDocument();
    expect(sent('PUT')).toHaveLength(1);

    // The person sends again all the same, and the present password is refused. That says nothing about the first try.
    backend.beforeNext(PASSWORD_PATH, () => problem(400, 'CURRENT_PASSWORD_WRONG'));
    await user.click(button('Đổi mật khẩu'));
    await waitFor(() => {
      expect(field('Mật khẩu hiện tại')).toHaveAccessibleDescription(
        'Mật khẩu hiện tại không đúng.',
      );
    });
    expect(document.body).not.toHaveTextContent(/hiệu lực|Đã đổi mật khẩu/);
  });

  it('is unclear after a timeout that has cost the login too', async () => {
    const { user } = await open_();
    backend.afterNext(PASSWORD_PATH, () => {
      throw new LostAnswer();
    });

    await submit(user);

    await heading('Đăng nhập');
    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Chưa rõ mật khẩu đã được đổi hay chưa');
    expect(alert).toHaveTextContent(/mật khẩu mới trước, rồi tới mật khẩu cũ.*Quên mật khẩu/);
    expect(document.body).not.toHaveTextContent('Đã đổi mật khẩu');
    expect(sent('PUT')).toHaveLength(1);
  });

  it('shows a wrong present password at its field and keeps the text', async () => {
    const { user, coordinator } = await open_();
    const number = coordinator.number;
    await submit(user, 'not my password');

    await waitFor(() => {
      expect(field('Mật khẩu hiện tại')).toHaveAccessibleDescription(
        'Mật khẩu hiện tại không đúng.',
      );
    });
    expect(field('Mật khẩu hiện tại')).toHaveFocus();
    expect(field('Mật khẩu mới')).toHaveValue(NEW_PASSWORD);
    expect(coordinator.number).toBe(number);
  });

  it('tells how long to wait after too many tries (RL-7)', async () => {
    const { user } = await open_();
    const answer = problem(429, 'RATE_LIMITED');
    backend.beforeNext(PASSWORD_PATH, () => ({
      ...answer,
      headers: { ...answer.headers, 'Retry-After': '750' },
    }));
    await submit(user);
    expect(await screen.findByRole('alert')).toHaveTextContent('Hãy thử lại sau 13 phút.');
  });

  it('shows at the new password that the server finds it too easy', async () => {
    const { user } = await open_();
    backend.beforeNext(PASSWORD_PATH, () =>
      problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'newPassword', message: 'raw' }] }),
    );
    await submit(user, PASSWORD, 'aaaaaaaaaaaaaaa');
    await waitFor(() => {
      expect(field('Mật khẩu mới')).toHaveAccessibleDescription(/quá dễ đoán/);
    });
  });

  it.each([
    ['ế'.repeat(25), 'Mật khẩu quá dài.'],
    ['ngắn', 'Cần thêm 11 ký tự.'],
  ])('is not sent as "%s"', async (next, text) => {
    const { user } = await open_();
    await submit(user, 'old', next);
    await waitFor(() => {
      expect(field('Mật khẩu mới')).toHaveAccessibleDescription(new RegExp(text));
    });
    expect(sent('PUT')).toEqual([]);
  });

  it('is sent once, however often the button is pressed, and exactly as typed', async () => {
    const { user } = await open_();
    const bodies: unknown[] = [];
    const slow = gate();
    backend.beforeNext(PASSWORD_PATH, async ({ body }: FakeRequest) => {
      bodies.push(body);
      await slow.step();
      return undefined;
    });
    await user.type(field('Mật khẩu hiện tại'), PASSWORD);
    await user.type(field('Mật khẩu mới'), `  ${NEW_PASSWORD} `);
    await user.dblClick(button('Đổi mật khẩu'));
    await slow.arrived;
    await user.click(button('Đang đổi…'));
    slow.open();

    expect(await screen.findByText('Đã đổi mật khẩu')).toBeVisible();
    expect(bodies).toEqual([{ currentPassword: PASSWORD, newPassword: `  ${NEW_PASSWORD} ` }]);
    expect(sent('PUT')).toHaveLength(1);
  });

  it('works with password managers', async () => {
    await open_();
    expect(field('Mật khẩu hiện tại')).toHaveAttribute('autocomplete', 'current-password');
    expect(field('Mật khẩu mới')).toHaveAttribute('autocomplete', 'new-password');
    const form = field('Mật khẩu mới').closest('form');
    expect(form?.querySelector('[autocomplete=username]')).toHaveValue(AN);
  });
});

describe('addresses', () => {
  const card = (text: string) => {
    const found = screen.getAllByRole('listitem').find((item) => item.textContent.includes(text));
    if (!found) throw new Error(`no card with ${text}`);
    return found;
  };
  const link = (name: RegExp) => screen.getByRole('link', { name });

  async function fill(user: User, street = 'Tầng 3, toà nhà Ví Dụ') {
    await user.type(field('Người nhận'), ' An (văn phòng) ');
    await user.type(field('Số điện thoại'), '+84 24.1234 5678');
    await user.type(field('Tỉnh / Thành phố'), 'Tỉnh Ví Dụ');
    await user.type(field('Xã / Phường / Đặc khu'), 'Xã Ví Dụ');
    await user.type(field('Số nhà, đường, thôn'), street);
  }

  it('begin empty, and the first one is the default whatever is chosen', async () => {
    const { user, router } = await open(LIST, 'Địa chỉ');
    expect(await screen.findByText('Chưa có địa chỉ nào')).toBeVisible();
    await user.click(link(/^Thêm địa chỉ$/));

    await heading('Thêm địa chỉ');
    const box = await screen.findByRole('checkbox');
    expect(box).toBeChecked();
    expect(box).toBeDisabled();
    expect(box).toHaveAccessibleDescription('Địa chỉ đầu tiên luôn là mặc định.');
    await fill(user);
    await user.click(button('Lưu địa chỉ'));

    await heading('Địa chỉ');
    expect(await screen.findByText('Đã lưu địa chỉ')).toBeVisible();
    await waitFor(() => {
      expect(card('An (văn phòng)')).toHaveFocus();
    });
    expect(card('An (văn phòng)')).toHaveTextContent(
      /Mặc định024 1234 5678Tầng 3, toà nhà Ví DụXã Ví Dụ, Tỉnh Ví Dụ/,
    );
    expect(backend.addressesOf(AN)).toMatchObject([
      { recipient: 'An (văn phòng)', phone: '02412345678', isDefault: true },
    ]);
    // An ID in the history of the browser would survive on the disk.
    expect(router.state.location.state).toBeNull();
  });

  it('show the default first, and say it when there is none', async () => {
    const first = backend.addAddress(AN, { street: 'Một' });
    backend.addAddress(AN, { street: 'Hai' });
    const { user } = await open(LIST, 'Địa chỉ');

    await screen.findByText('Một');
    expect(screen.queryByText('Hãy chọn địa chỉ mặc định.')).not.toBeInTheDocument();
    expect(within(card('Một')).queryByRole('link', { name: /^Đặt làm/ })).toBeNull();

    await user.click(within(card('Một')).getByRole('button', { name: /^Xoá địa chỉ của/ }));
    expect(screen.getByRole('dialog')).toHaveAccessibleDescription(
      `${first.recipient}, Một. Sau khi xoá, bạn không còn địa chỉ mặc định.`,
    );
    expect(screen.getByRole('dialog')).not.toHaveTextContent('Đơn hàng');
    expect(button('Giữ lại')).toHaveFocus();
    await user.dblClick(button('Xoá địa chỉ'));

    expect(await screen.findByText('Hãy chọn địa chỉ mặc định.')).toBeVisible();
    expect(screen.getByRole('status')).toHaveTextContent('Đã xoá địa chỉ');
    expect(await heading('Địa chỉ')).toHaveFocus();
    expect(sent('DELETE')).toHaveLength(1);
    expect(backend.addressesOf(AN)).toMatchObject([{ street: 'Hai', isDefault: false }]);
  });

  it('are kept when the question is answered with no', async () => {
    backend.addAddress(AN);
    const { user } = await open(LIST, 'Địa chỉ');
    await user.click(await screen.findByRole('button', { name: /^Xoá địa chỉ của/ }));
    await user.click(button('Giữ lại'));

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    expect(sent('DELETE')).toEqual([]);
  });

  it('are not deleted twice when the answer is lost, and the list is read again', async () => {
    backend.addAddress(AN);
    const { user } = await open(LIST, 'Địa chỉ');
    await user.click(await screen.findByRole('button', { name: /^Xoá địa chỉ của/ }));
    const { id } = backend.addressesOf(AN)[0] ?? { id: '' };
    backend.afterNext(`${ADDRESSES}/${id}`, () => {
      throw new LostAnswer();
    });
    await user.click(button('Xoá địa chỉ'));

    expect(await screen.findByText(/Chưa rõ địa chỉ đã được xoá/)).toBeVisible();
    expect(await screen.findByText('Chưa có địa chỉ nào')).toBeVisible();
    expect(sent('DELETE')).toHaveLength(1);
  });

  it('that somebody else has deleted are reported and disappear', async () => {
    const { id } = backend.addAddress(AN);
    const { user } = await open(LIST, 'Địa chỉ');
    await user.click(await screen.findByRole('button', { name: /^Xoá địa chỉ của/ }));
    backend.beforeNext(`${ADDRESSES}/${id}`, () => problem(404, 'NOT_FOUND'));
    await user.click(button('Xoá địa chỉ'));
    expect(await screen.findByText('Địa chỉ này không còn')).toBeVisible();
    expect(sent('GET', ADDRESSES)).toHaveLength(1);
  });

  it('are chosen as default on the page for editing, never silently', async () => {
    backend.addAddress(AN, { street: 'Một' });
    backend.addAddress(AN, { street: 'Hai' });
    const { user } = await open(LIST, 'Địa chỉ');
    await screen.findByText('Hai');
    await user.click(within(card('Hai')).getByRole('link', { name: /^Đặt làm mặc định/ }));

    await heading('Sửa địa chỉ');
    expect(await screen.findByRole('checkbox')).toBeChecked();
    expect(sent('PUT')).toEqual([]);
    await user.click(button('Lưu địa chỉ'));

    await heading('Địa chỉ');
    await waitFor(() => {
      expect(backend.addressesOf(AN)).toMatchObject([
        { street: 'Hai', isDefault: true },
        { street: 'Một', isDefault: false },
      ]);
    });
  });

  it('cannot stop being the default on their own page', async () => {
    const { id } = backend.addAddress(AN);
    const { user } = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    expect(await screen.findByRole('checkbox')).toBeDisabled();
    await retype(user, 'Số nhà, đường, thôn', 'Số 99');
    await user.click(button('Lưu địa chỉ'));
    await heading('Địa chỉ');
    expect(backend.addressesOf(AN)).toMatchObject([{ street: 'Số 99', isDefault: true }]);
  });

  it('are at most 20: an explanation instead of the button and of the form', async () => {
    for (let i = 0; i < 20; i++) backend.addAddress(AN, { street: `Số ${i.toString()}` });
    const { router } = await open(LIST, 'Địa chỉ');
    expect(await screen.findByText(/Bạn đã có 20 địa chỉ/)).toBeVisible();
    expect(screen.queryByRole('link', { name: 'Thêm địa chỉ' })).not.toBeInTheDocument();
    await act(() => router.navigate(`${LIST}/new`));
    expect(await screen.findByText(/là số tối đa/)).toBeVisible();
    expect(screen.queryByLabelText('Người nhận')).not.toBeInTheDocument();
  });

  it('that reach the limit meanwhile are refused in our own words, with the text kept', async () => {
    for (let i = 0; i < 19; i++) backend.addAddress(AN);
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    backend.addAddress(AN);
    await fill(user);
    await user.click(button('Lưu địa chỉ'));
    expect(await screen.findByRole('alert')).toHaveTextContent('Đã đủ 20 địa chỉ');
    expect(field('Tỉnh / Thành phố')).toHaveValue('Tỉnh Ví Dụ');
  });

  it('are not sent again when the answer is lost', async () => {
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    backend.afterNext(ADDRESSES, () => {
      throw new LostAnswer();
    });
    await fill(user);
    await user.dblClick(button('Lưu địa chỉ'));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      /Chưa rõ địa chỉ đã được lưu hay chưa.*xem danh sách địa chỉ/,
    );
    await settle();
    expect(sent('POST')).toHaveLength(1);
    expect(field('Tỉnh / Thành phố')).toHaveValue('Tỉnh Ví Dụ');
    await user.click(link(/xem danh sách/));
    expect(await screen.findByText('Tầng 3, toà nhà Ví Dụ')).toBeVisible();
  });

  it('are checked before sending, and the first wrong field gets the focus', async () => {
    backend.addAddress(AN);
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await user.type(await screen.findByLabelText('Số điện thoại'), '09012');
    await user.click(button('Lưu địa chỉ'));
    await waitFor(() => {
      expect(field('Người nhận')).toHaveFocus();
    });
    expect(field('Số điện thoại')).toHaveAccessibleDescription(/di động 10 chữ số.*số bàn/);
    expect(field('Xã / Phường / Đặc khu')).toHaveAccessibleDescription(
      /Dùng tên hiện nay.*Hãy nhập xã/,
    );
    expect(sent('POST')).toEqual([]);
  });

  it('show fields that only the server refuses', async () => {
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    backend.beforeNext(ADDRESSES, () =>
      problem(400, 'VALIDATION_FAILED', { errors: [{ field: 'ward', message: 'raw' }] }),
    );
    await fill(user);
    await user.click(button('Lưu địa chỉ'));
    await waitFor(() => {
      expect(field('Xã / Phường / Đặc khu')).toHaveFocus();
    });
    expect(document.body).not.toHaveTextContent('raw');
  });

  it('that cannot be read never look like none, and can be tried again', async () => {
    backend.addAddress(AN, { street: 'Một' });
    await elsewhere.logIn(AN);
    backend.beforeNext(ADDRESSES, () => problem(500, 'INTERNAL_ERROR'));
    const { user } = renderApp(LIST);
    const alert = await screen.findByRole('alert');
    expect(alert).toHaveTextContent('Không tải được địa chỉ');
    expect(alert).toHaveTextContent('Mã yêu cầu: test-request-1');
    expect(screen.queryByText('Chưa có địa chỉ nào')).not.toBeInTheDocument();
    await user.click(button('Thử lại'));
    expect(await screen.findByText('Một')).toBeVisible();
  });

  it('with a wrong form are not shown at all', async () => {
    await elsewhere.logIn(AN);
    const good = backend.addAddress(AN, { street: 'Một' });
    backend.beforeNext(ADDRESSES, () => ({
      status: 200,
      body: { items: [good, { ...good, id: '../../auth/logout' }] },
    }));
    renderApp(LIST);
    expect(await screen.findByRole('alert')).toHaveTextContent('Không tải được địa chỉ');
    expect(screen.queryByText('Một')).not.toBeInTheDocument();
  });

  describe('that changed since the form was opened', () => {
    async function editing() {
      const address = backend.addAddress(AN, { street: 'Cũ' });
      const app = await open(`${LIST}/${address.id}/edit`, 'Sửa địa chỉ');
      await screen.findByLabelText('Người nhận');
      await retype(app.user, 'Người nhận', 'Tôi sửa');
      return { ...app, address };
    }

    it('are not overwritten, and can be loaded again', async () => {
      const { user, address } = await editing();
      address.street = 'Mới từ nơi khác';
      await user.click(button('Lưu địa chỉ'));

      const alert = await screen.findByRole('alert');
      expect(alert).toHaveTextContent('Địa chỉ này vừa được thay đổi ở nơi khác');
      // Trying again is no way around it.
      await user.click(button('Lưu địa chỉ'));
      await settle();
      expect(sent('PUT')).toEqual([]);

      await user.click(button('Tải lại địa chỉ'));
      expect(field('Số nhà, đường, thôn')).toHaveValue('Mới từ nơi khác');
      expect(field('Người nhận')).toHaveValue('Nguyễn Văn An');
      await retype(user, 'Người nhận', 'Tôi sửa');
      await user.click(button('Lưu địa chỉ'));
      await heading('Địa chỉ');
      expect(address).toMatchObject({ recipient: 'Tôi sửa', street: 'Mới từ nơi khác' });
    });

    it('also when only the default has moved', async () => {
      const { user } = await editing();
      backend.addAddress(AN, { isDefault: true });
      await user.click(button('Lưu địa chỉ'));
      expect(await screen.findByRole('alert')).toHaveTextContent('thay đổi ở nơi khác');
      expect(sent('PUT')).toEqual([]);
    });

    it('lead back to the list when they are gone', async () => {
      const { user, address } = await editing();
      backend.beforeNext(`${ADDRESSES}/${address.id}`, () => problem(404, 'NOT_FOUND'));
      await user.click(button('Lưu địa chỉ'));
      await heading('Địa chỉ');
      expect(screen.getByText('Địa chỉ này không còn')).toBeVisible();
    });

    it('say "not sent" when the check before it fails', async () => {
      const { user } = await editing();
      backend.beforeNext(ADDRESSES, () => {
        throw new LostAnswer();
      });
      await user.click(button('Lưu địa chỉ'));
      expect(await screen.findByRole('alert')).toHaveTextContent('Không kết nối được');
      expect(screen.getByRole('alert')).not.toHaveTextContent('Chưa rõ');
      expect(sent('PUT')).toEqual([]);
    });
  });

  it.each(['of somebody else', 'that never existed'])(
    'an address %s is just gone',
    async (kind) => {
      const id =
        kind === 'of somebody else'
          ? backend.addAddress(BINH, { street: 'Nhà Bình' }).id
          : '00000000-0000-7000-8000-ffffffffffff';
      await elsewhere.logIn(AN);
      const { router } = renderApp(`${LIST}/${id}/edit`);
      expect(await screen.findByText('Địa chỉ này không còn')).toBeVisible();
      expect(router.state.location.pathname).toBe(LIST);
      expect(document.body).not.toHaveTextContent('Nhà Bình');
    },
  );

  it('a late answer does not lead away from the page that was opened meanwhile', async () => {
    const { user, router } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    await fill(user);
    const slow = gate();
    backend.afterNext(ADDRESSES, slow.step);
    await user.click(button('Lưu địa chỉ'));
    await slow.arrived;
    await act(() => router.navigate('/account/profile'));
    slow.open();
    await settle();
    expect(router.state.location.pathname).toBe('/account/profile');
  });

  it('work when React runs everything twice, as in development', async () => {
    backend.addAddress(AN);
    const { user } = await open(LIST, 'Địa chỉ', StrictMode);
    await user.click(await screen.findByRole('button', { name: /^Xoá địa chỉ của/ }));
    await settle();
    expect(screen.getByRole('dialog')).toBeVisible();
    await user.click(button('Xoá địa chỉ'));
    expect(await screen.findByText('Chưa có địa chỉ nào')).toBeVisible();
  });
});

describe('when the session changes while a page is open', () => {
  it('the list is read again after a new session of the same account', async () => {
    backend.addAddress(AN, { street: 'Một' });
    const { queryClient } = await open(LIST, 'Địa chỉ');
    await screen.findByText('Một');
    backend.log.length = 0;
    backend.addAddress(AN, { street: 'Hai' });

    await act(() => elsewhere.changePassword());

    expect(await screen.findByText('Hai')).toBeVisible();
    expect(sent('GET', ADDRESSES)).toHaveLength(1);
    // Of the session before nothing is left.
    expect(queryClient.getQueryCache().findAll({ queryKey: ['account'] })).toHaveLength(1);
  });

  it('the list belongs to the new account and shows nothing of the old one', async () => {
    backend.addAddress(AN, { street: 'Nhà An' });
    backend.addAddress(BINH, { street: 'Nhà Bình' });
    const app = await open(LIST, 'Địa chỉ');
    await screen.findByText('Nhà An');
    // The answer of the old session arrives after the login as somebody else.
    const slow = gate();
    backend.afterNext(ADDRESSES, slow.step);
    const late = app.queryClient.refetchQueries({ queryKey: ['account'] });
    await slow.arrived;

    await act(async () => {
      await elsewhere.logOut();
      await elsewhere.logIn(BINH);
    });
    // Only when the list of Bình is there: otherwise it would write over what came late, and hide the mistake.
    expect(await screen.findByText('Nhà Bình')).toBeVisible();
    const mixed = recordStates(() => shown().includes('Nhà An'));
    slow.open();
    await act(() => late);
    await settle();
    expect(mixed()).toEqual([]);
    expect(shown()).toContain('Nhà Bình');
    expect(shown()).not.toContain('Nhà An');
    expect(cached(app)).toContain('Nhà Bình');
    expect(cached(app)).not.toContain('Nhà An');
  });

  it('the list that is read again leaves the focus where it is', async () => {
    backend.addAddress(AN);
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    for (const label of [
      'Người nhận',
      'Tỉnh / Thành phố',
      'Xã / Phường / Đặc khu',
      'Số nhà, đường, thôn',
    ]) {
      await user.type(field(label), 'Mới');
    }
    await user.type(field('Số điện thoại'), '0912345678');
    await user.click(button('Lưu địa chỉ'));
    await waitFor(() => {
      expect(document.activeElement).toHaveTextContent(/^Mới/);
    });
    const menu = button('Tài khoản: An');
    await user.click(menu);

    await act(() => elsewhere.changePassword());
    await waitFor(() => {
      expect(screen.getAllByRole('listitem').at(-1)).toHaveTextContent(/^Mới/);
    });
    await settle();
    expect(menu).toHaveFocus();
    expect(menu).toHaveAttribute('aria-expanded', 'true');
  });

  it('a logout that was not done is told, even if the menu was closed meanwhile', async () => {
    const { user } = await open('/account/profile', 'Hồ sơ');
    // Refused before it has reached the server: another tab has got a new session first.
    const change = gate();
    await other.refresh();
    const changing = other.change(async (send) => {
      await change.step();
      await send(changePassword({ currentPassword: PASSWORD, newPassword: NEW_PASSWORD }));
    });
    await change.arrived;
    await user.click(button('Tài khoản: An'));
    await user.click(button('Đăng xuất'));
    await user.click(screen.getByRole('heading', { level: 1 }));
    change.open();
    await act(() => changing);

    const text = await screen.findByText('Phiên đăng nhập đã thay đổi');
    expect(text.closest('[hidden]')).toBeNull();
    expect(sent('POST', '/api/v1/auth/logout')).toEqual([]);
  });

  it.each(['Bình', 'nobody'])(
    'a tab that has heard nothing does not load data under the name of An when %s is logged in',
    async (now) => {
      backend.addAddress(BINH, { street: 'Nhà Bình' });
      const { user, coordinator } = await open('/account/profile', 'Hồ sơ');
      coordinator.close();
      await elsewhere.logOut();
      if (now === 'Bình') await elsewhere.logIn(BINH);
      expect(button('Tài khoản: An')).toBeVisible();

      // Every state that was drawn, not only the last one.
      const mixed = recordStates(() => isLoggedIn('An') && shown().includes('Nhà Bình'));
      const nav = screen.getByRole('navigation', { name: 'Tài khoản' });
      await user.click(within(nav).getByRole('link', { name: 'Địa chỉ' }));

      if (now === 'Bình') {
        expect(await screen.findByRole('button', { name: 'Tài khoản: Bình' })).toBeVisible();
        expect(await screen.findByText('Nhà Bình')).toBeVisible();
      } else {
        await heading('Đăng nhập');
      }
      expect(mixed()).toEqual([]);
    },
  );

  it('a form is emptied, and after the login the data is read again', async () => {
    const { id } = backend.addAddress(AN, { street: 'Trên máy chủ' });
    const { user, router } = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    await screen.findByLabelText('Người nhận');
    await retype(user, 'Người nhận', 'Gõ dở');

    await act(() => elsewhere.logOut());

    await heading('Đăng nhập');
    expect(router.state.location.search).toBe(`?next=${encodeURIComponent(`${LIST}/${id}/edit`)}`);
    await user.type(field('Email'), AN);
    await user.type(field('Mật khẩu'), `${PASSWORD}{Enter}`);
    await heading('Sửa địa chỉ');
    expect(await screen.findByLabelText('Người nhận')).toHaveValue('Nguyễn Văn An');
    expect(stored()).not.toContain('Gõ dở');
  });

  it('a form of An is never sent for Bình, not even in the moment before it disappears', async () => {
    const { coordinator, user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    for (const label of [
      'Người nhận',
      'Tỉnh / Thành phố',
      'Xã / Phường / Đặc khu',
      'Số nhà, đường, thôn',
    ]) {
      await user.type(field(label), 'Bí mật của An');
    }
    await user.type(field('Số điện thoại'), '0912345678');
    // This tab hears nothing of the change, and then notices it a moment before the click.
    coordinator.close();
    await elsewhere.logOut();
    await elsewhere.logIn(BINH);
    const form = field('Người nhận').closest('form');
    await coordinator.refresh();
    expect(coordinator.present).toMatchObject({ user: { email: BINH } });
    if (form) fireEvent.submit(form);
    await settle();

    expect(sent('POST', ADDRESSES)).toEqual([]);
    expect(backend.addressesOf(BINH)).toEqual([]);
  });

  it('a form of An goes with everything in it when the tab learns at once that Bình is there', async () => {
    const { id } = backend.addAddress(AN, { street: 'Nhà An' });
    backend.addAddress(BINH, { street: 'Nhà Bình' });
    const app = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    await screen.findByLabelText('Người nhận');
    await retype(app.user, 'Người nhận', 'Bí mật của An');
    const input = field('Người nhận');
    expect(shown()).toContain('Bí mật của An');
    // No page of the login in between, which would remove the form in any case.
    app.coordinator.close();
    await elsewhere.logOut();
    await elsewhere.logIn(BINH);
    await act(() => app.coordinator.refresh());

    await waitFor(() => {
      expect(input.isConnected).toBe(false);
    });
    expect(await screen.findByText('Nhà Bình')).toBeVisible();
    expect(shown()).not.toMatch(/Bí mật của An|Nhà An/);
    expect(cached(app)).toContain('Nhà Bình');
    expect(cached(app)).not.toMatch(/Bí mật của An|Nhà An/);
  });

  it('the result of a change by An is not told to Bình, who has waited for it', async () => {
    const app = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await screen.findByLabelText('Người nhận');
    for (const label of [
      'Người nhận',
      'Tỉnh / Thành phố',
      'Xã / Phường / Đặc khu',
      'Số nhà, đường, thôn',
    ]) {
      await app.user.type(field(label), 'Bí mật của An');
    }
    await app.user.type(field('Số điện thoại'), '0912345678');
    await other.refresh();
    const slow = gate();
    backend.afterNext(ADDRESSES, slow.step);
    await app.user.click(button('Lưu địa chỉ'));
    await slow.arrived;
    const change = elsewhere.logOut().then(() => elsewhere.logIn(BINH));
    await settle();
    // The logout waits for the answer to the change.
    expect(sent('POST', '/api/v1/auth/logout')).toEqual([]);

    const mixed = recordStates(
      () => isLoggedIn('Bình') && /Bí mật của An|Đã lưu địa chỉ/.test(shown()),
    );
    slow.open();
    await act(() => change);

    expect(await screen.findByRole('button', { name: 'Tài khoản: Bình' })).toBeVisible();
    expect(await screen.findByText('Chưa có địa chỉ nào')).toBeVisible();
    await settle();
    expect(mixed()).toEqual([]);
    expect(cached(app)).not.toContain('Bí mật của An');
    expect(backend.addressesOf(AN)).toHaveLength(1);
  });

  it('a change that was waiting is not sent in a new session of the same account, but the next click is', async () => {
    const { id } = backend.addAddress(AN);
    const { user } = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    await screen.findByLabelText('Người nhận');
    await retype(user, 'Người nhận', 'Gõ dở');
    const slow = gate();
    backend.beforeNext(PASSWORD_PATH, async () => {
      await slow.step();
      return undefined;
    });
    const changing = elsewhere.changePassword();
    await slow.arrived;
    await user.click(button('Lưu địa chỉ'));
    await settle();
    slow.open();
    await act(() => changing);

    expect(await screen.findByText('Phiên đăng nhập đã thay đổi')).toBeVisible();
    await settle();
    expect(sent('PUT', ADDRESSES)).toEqual([]);
    expect(field('Người nhận')).toHaveValue('Gõ dở');

    await user.click(button('Lưu địa chỉ'));
    await heading('Địa chỉ');
    expect(sent('PUT', ADDRESSES)).toHaveLength(1);
  });

  it('a late answer of the check before saving belongs to the session before, and nothing is sent', async () => {
    const { id } = backend.addAddress(AN);
    const { user } = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    await screen.findByLabelText('Người nhận');
    await retype(user, 'Người nhận', 'Gõ dở');
    const slow = gate();
    backend.afterNext(ADDRESSES, slow.step);
    await user.click(button('Lưu địa chỉ'));
    await slow.arrived;
    await act(() => elsewhere.changePassword());
    slow.open();

    expect(await screen.findByText('Phiên đăng nhập đã thay đổi')).toBeVisible();
    await settle();
    expect(sent('PUT', ADDRESSES)).toEqual([]);
    expect(field('Người nhận')).toHaveValue('Gõ dở');
  });

  it('typing goes on after a new session of the same account, and saving works', async () => {
    const { id } = backend.addAddress(AN);
    const { user } = await open(`${LIST}/${id}/edit`, 'Sửa địa chỉ');
    await screen.findByLabelText('Người nhận');
    await retype(user, 'Người nhận', 'Gõ dở');

    await act(() => elsewhere.changePassword());
    await settle();
    expect(field('Người nhận')).toHaveValue('Gõ dở');
    await user.click(button('Lưu địa chỉ'));

    await heading('Địa chỉ');
    expect(backend.addressesOf(AN)).toMatchObject([{ recipient: 'Gõ dở' }]);
  });

  it('a session that ends at the server is noticed when saving', async () => {
    const { user } = await open('/account/profile', 'Hồ sơ');
    backend.endSessionsOf(AN);
    await retype(user, 'Tên hiển thị', 'Mới');
    await user.click(button('Lưu'));
    await heading('Đăng nhập');
    expect(backend.accounts.get(AN)?.user.displayName).toBe('An');
  });
});

describe('the pages', () => {
  it('are closed to guests', async () => {
    for (const address of ['/account', '/account/profile', LIST, `${LIST}/new`]) {
      const { router } = renderApp(address);
      await waitFor(() => {
        expect(router.state.location.pathname).toBe('/login');
      });
    }
    expect(sent('GET', ADDRESSES)).toEqual([]);
  });

  it('lead to each other, and mark where one is', async () => {
    const { user, router } = await open('/account', 'Hồ sơ');
    expect(router.state.location.pathname).toBe('/account/profile');
    const nav = screen.getByRole('navigation', { name: 'Tài khoản' });
    expect(within(nav).getByRole('link', { current: 'page' })).toHaveTextContent('Hồ sơ');
    await user.click(within(nav).getByRole('link', { name: 'Địa chỉ' }));
    expect(await heading('Địa chỉ')).toHaveFocus();
    expect(within(nav).getByRole('link', { current: 'page' })).toHaveTextContent('Địa chỉ');
  });

  it('have a menu that closes with Escape, with a link and with a click beside it', async () => {
    const { user } = await open('/account/profile', 'Hồ sơ');
    const menu = button('Tài khoản: An');
    const isOpen = () => menu.getAttribute('aria-expanded') === 'true';

    await user.click(menu);
    expect(isOpen()).toBe(true);
    await user.tab();
    await user.keyboard('{Escape}');
    expect(isOpen()).toBe(false);
    expect(menu).toHaveFocus();
    await user.click(menu);
    await user.click(screen.getByRole('heading', { level: 1 }));
    expect(isOpen()).toBe(false);
    await user.click(menu);
    await user.click(within(menu.parentElement ?? menu).getByRole('link', { name: 'Địa chỉ' }));
    await heading('Địa chỉ');
    expect(isOpen()).toBe(false);
  });

  it('store nothing in the browser', async () => {
    const write = vi.spyOn(Storage.prototype, 'setItem');
    const { user } = await open(`${LIST}/new`, 'Thêm địa chỉ');
    await user.type(await screen.findByLabelText('Người nhận'), 'Riêng tư');
    await user.type(field('Số điện thoại'), '0912345678');
    expect(write).not.toHaveBeenCalled();
    expect(stored()).toBe(JSON.stringify([[], [], window.history.state]));
    expect(stored()).not.toMatch(/Riêng tư|0912345678|an@example/);
  });
});
