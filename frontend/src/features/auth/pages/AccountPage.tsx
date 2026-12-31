import { useState } from 'react';
import { useCoordinator, useSession } from '../../../shared/session/SessionProvider';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { logout } from '../api/auth';
import { FailureAlert } from '../components/FailureAlert';
import { useAction } from '../lib/form';

/** Stands in for the account pages until M2-09. Shows only what is true: who is logged in, and the way out. */
export function AccountPage() {
  const session = useSession();
  const coordinator = useCoordinator();
  const { run, failure } = useAction();
  const [busy, setBusy] = useState(false);
  if (session.status !== 'authenticated') return null;

  async function leave() {
    setBusy(true);
    await run(
      () => coordinator.change((send) => send(logout), { isLogout: true }),
      // What counts is the state afterwards: the session may have ended already, or without an answer.
      () => coordinator.present?.status !== 'authenticated',
    );
    setBusy(false);
  }

  return (
    <div className="grid justify-items-start gap-4">
      <title>Tài khoản · CUN</title>
      <PageHeading>Tài khoản</PageHeading>
      <FailureAlert failure={failure} />
      <p className="wrap-anywhere">
        Bạn đang đăng nhập với tên <strong>{session.user.displayName}</strong> ({session.user.email}
        ).
      </p>
      <p className="text-text-muted">Trang hồ sơ và địa chỉ chưa mở.</p>
      <Button variant="outline" busy={busy} onClick={() => void leave()}>
        {busy ? 'Đang đăng xuất…' : 'Đăng xuất'}
      </Button>
    </div>
  );
}
