import { useState } from 'react';
import { Navigate, Outlet, useLocation, useSearchParams } from 'react-router';
import { AccountProvider } from '../../../shared/session/account';
import type { PasswordChange } from '../../../shared/session/session';
import { useCoordinator, useSession } from '../../../shared/session/SessionProvider';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { FormSkeleton } from '../../../shared/ui/Skeleton';
import { useAuthContext } from '../lib/arrival';
import { UNSUPPORTED } from '../../../shared/lib/errorText';
import { loginPath, returnPath } from '../lib/returnPath';

/** Pages of an account. Only for convenience: the backend decides about every request (docs/ARCHITECTURE.md). */
export function RequireLogin() {
  const session = useSession();
  const { pathname, search } = useLocation();
  switch (session.status) {
    case 'initializing':
      return <FormSkeleton />;
    case 'anonymous':
      return <Navigate to={loginPath(pathname + search)} replace />;
    case 'authenticated':
      // Another account gets new pages, so nothing of the one before stays in them.
      return (
        <AccountProvider key={session.user.id} user={session.user}>
          <Outlet />
        </AccountProvider>
      );
    case 'unavailable':
      return (
        <Unavailable
          logoutUnconfirmed={session.logoutUnconfirmed}
          passwordChange={session.passwordChange}
        />
      );
    case 'unsupported':
      return (
        <Alert tone={UNSUPPORTED.tone} title={UNSUPPORTED.title}>
          {UNSUPPORTED.text}
        </Alert>
      );
  }
}

/** Login and registration. Leads away as soon as somebody is logged in, also when that happens in another tab. */
export function GuestOnly() {
  const session = useSession();
  const context = useAuthContext();
  const [parameters] = useSearchParams();
  if (session.status === 'initializing') return <FormSkeleton />;
  if (session.status === 'authenticated') {
    return <Navigate to={returnPath(parameters.get('next'))} replace />;
  }
  return (
    <>
      {/* The form stays, so that nobody loses what they have typed. Submitting asks the server again. */}
      <Outlet context={context} />
      {session.status === 'unavailable' && <CheckAgain />}
    </>
  );
}

function CheckAgain() {
  const { retry, busy } = useRetry();
  return (
    <div className="grid gap-2 text-center text-text-muted">
      <p>Chưa kiểm tra được bạn đã đăng nhập hay chưa.</p>
      <Button variant="outline" busy={busy} onClick={retry}>
        Kiểm tra lại
      </Button>
    </div>
  );
}

function Unavailable({
  logoutUnconfirmed,
  passwordChange,
}: {
  logoutUnconfirmed: boolean;
  passwordChange: PasswordChange | undefined;
}) {
  const { retry, busy } = useRetry();
  const title = logoutUnconfirmed ? 'Chưa xác nhận được đăng xuất' : 'Không kết nối được';
  return (
    <div className="grid justify-items-start gap-4">
      <title>{`${title} · CUN`}</title>
      <PageHeading takeFocus>{title}</PageHeading>
      {passwordChange && <PasswordChangeNotice result={passwordChange} />}
      <p className="text-text-muted">
        {logoutUnconfirmed
          ? 'Máy chủ không trả lời, nên có thể bạn vẫn đang đăng nhập. Hãy kiểm tra lại trước khi rời máy này.'
          : 'Chưa kiểm tra được bạn đã đăng nhập hay chưa. Hãy kiểm tra mạng rồi thử lại.'}
      </p>
      <Button busy={busy} onClick={retry}>
        Kiểm tra lại
      </Button>
    </div>
  );
}

/** After a password change that the login has not survived, or of which nobody knows. The form is gone by then. */
export function PasswordChangeNotice({ result }: { result: PasswordChange }) {
  return result === 'done' ? (
    <Alert tone="success" title="Đã đổi mật khẩu" keepFocus>
      Từ bây giờ, hãy đăng nhập bằng mật khẩu mới.
    </Alert>
  ) : (
    <Alert tone="warning" title="Chưa rõ mật khẩu đã được đổi hay chưa" keepFocus>
      Khi đăng nhập, hãy thử mật khẩu mới trước, rồi tới mật khẩu cũ. Nếu không vào được, hãy dùng
      “Quên mật khẩu?”.
    </Alert>
  );
}

function useRetry() {
  const coordinator = useCoordinator();
  const [busy, setBusy] = useState(false);
  return {
    busy,
    retry: () => {
      setBusy(true);
      void coordinator.refresh().finally(() => {
        setBusy(false);
      });
    },
  };
}
