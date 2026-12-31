import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { hasCode, isUnclear } from '../../../shared/api/client';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { PASSWORD_HINT, PASSWORD_REFUSED } from '../../../shared/lib/passwordTexts';
import { useAccount } from '../../../shared/session/account';
import { useCoordinator, useSession } from '../../../shared/session/SessionProvider';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { PasswordField, TextField } from '../../../shared/ui/TextField';
import { changePassword, changeProfile } from '../api/account';
import { Panel } from '../components/Panel';
import { passwordSchema, profileSchema } from '../schemas/schemas';

/** SF-11. Two forms that know nothing of each other: each one saves alone and tells its own result. */
export function ProfilePage() {
  return (
    <div className="grid gap-4">
      <title>Hồ sơ · CUN</title>
      <PageHeading>Hồ sơ</PageHeading>
      <Panel>
        <NameForm />
      </Panel>
      <Panel>
        <PasswordForm />
      </Panel>
    </div>
  );
}

function NameForm() {
  const { user, send } = useAccount();
  const coordinator = useCoordinator();
  const session = useSession();
  const isOutdated = session.status === 'authenticated' && session.isOutdated === true;
  const { run, failure } = useAction();
  const [isSaved, setSaved] = useState(false);
  /** Changes after each click on the button, so that its result is announced. A reading by itself takes no focus. */
  const [round, setRound] = useState(0);
  const [reading, setReading] = useState(false);
  const form = useForm({
    resolver: zodResolver(profileSchema),
    defaultValues: { displayName: user.displayName },
  });
  const busy = form.formState.isSubmitting;

  // Follows a change in another tab, but never replaces what is being typed here.
  useEffect(() => {
    if (form.getValues('displayName') === form.formState.defaultValues?.displayName) {
      form.reset({ displayName: user.displayName });
    }
  }, [form, user.displayName]);

  const submit = form.handleSubmit((values) => {
    const displayName = values.displayName.trim();
    setSaved(false);
    return run(
      async () => {
        await send(changeProfile({ displayName }), { changesUser: true });
        form.reset({ displayName });
        setSaved(true);
      },
      (error) => showFieldErrors(form, error, { displayName: 'Hãy kiểm tra lại tên hiển thị.' }),
    );
  });

  async function readAgain() {
    setReading(true);
    await coordinator.refresh();
    setReading(false);
    setRound((before) => before + 1);
  }

  return (
    <>
      <h2 className="text-h2">Thông tin</h2>
      {isSaved && (
        <Alert key={round} tone={isOutdated ? 'warning' : 'success'} title="Đã lưu tên hiển thị">
          {isOutdated && (
            <>
              <p>
                Chưa đọc lại được thông tin từ máy chủ, nên phần đầu trang vẫn hiện tên cũ. Bạn
                không cần lưu lại.
              </p>
              <div className="mt-2">
                <Button variant="outline" busy={reading} onClick={() => void readAgain()}>
                  Cập nhật phần đầu trang
                </Button>
              </div>
            </>
          )}
        </Alert>
      )}
      <FailureAlert
        failure={failure}
        text={
          isUnclear(failure?.error)
            ? 'Chưa rõ tên đã được lưu hay chưa. Hãy tải lại trang để xem tên hiện tại trước khi lưu lại.'
            : undefined
        }
      />
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <TextField label="Tên hiển thị" autoComplete="name" {...field(form, 'displayName')} />
        <TextField
          label="Email"
          hint="Chưa thể đổi email."
          type="email"
          readOnly
          value={user.email}
        />
        <div>
          <Button type="submit" busy={busy}>
            {busy ? 'Đang lưu…' : 'Lưu'}
          </Button>
        </div>
      </form>
    </>
  );
}

function PasswordForm() {
  const { user, change } = useAccount();
  const { run, failure } = useAction();
  const [isChanged, setChanged] = useState(false);
  const form = useForm({
    resolver: zodResolver(passwordSchema),
    defaultValues: { currentPassword: '', newPassword: '' },
  });
  const busy = form.formState.isSubmitting;

  const submit = form.handleSubmit((values) => {
    setChanged(false);
    return run(
      async () => {
        // Success means only that the password was changed. If the login did not survive that, or nobody knows, this page is gone
        // by now, and the next one tells the rest (PasswordChange in session.ts).
        await change((sendInLock) => sendInLock(changePassword(values)), {
          isPasswordChange: true,
        });
        form.reset();
        setChanged(true);
      },
      (error) => {
        if (hasCode(error, 'CURRENT_PASSWORD_WRONG')) {
          form.setError(
            'currentPassword',
            { type: 'wrong', message: 'Mật khẩu hiện tại không đúng.' },
            { shouldFocus: true },
          );
          return true;
        }
        return showFieldErrors(form, error, {
          currentPassword: 'Mật khẩu này không hợp lệ.',
          newPassword: PASSWORD_REFUSED,
        });
      },
    );
  });

  return (
    <>
      <h2 className="text-h2">Đổi mật khẩu</h2>
      <p className="text-text-muted">Các thiết bị khác sẽ bị đăng xuất.</p>
      {isChanged && (
        <Alert tone="success" title="Đã đổi mật khẩu">
          Bạn vẫn đăng nhập trên trình duyệt này. Các thiết bị khác đã bị đăng xuất.
        </Alert>
      )}
      <FailureAlert
        failure={failure}
        text={
          isUnclear(failure?.error)
            ? 'Chưa rõ mật khẩu đã được đổi hay chưa. Đừng gửi lại ngay: hãy tải lại trang để xem bạn còn đăng nhập hay không. Muốn biết chắc, hãy đăng xuất rồi đăng nhập lại, thử mật khẩu mới trước rồi tới mật khẩu cũ. Nếu không vào được, hãy dùng “Quên mật khẩu?”.'
            : undefined
        }
      />
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        {/* Tells password managers which account they should update. */}
        <input type="text" autoComplete="username" value={user.email} readOnly hidden />
        <PasswordField
          label="Mật khẩu hiện tại"
          autoComplete="current-password"
          {...field(form, 'currentPassword')}
        />
        <PasswordField
          label="Mật khẩu mới"
          hint={PASSWORD_HINT}
          autoComplete="new-password"
          {...field(form, 'newPassword')}
        />
        <div>
          <Button type="submit" busy={busy}>
            {busy ? 'Đang đổi…' : 'Đổi mật khẩu'}
          </Button>
        </div>
      </form>
    </>
  );
}
