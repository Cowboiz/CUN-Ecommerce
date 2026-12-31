import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate } from 'react-router';
import { ApiError, hasCode } from '../../../shared/api/client';
import { useCoordinator, useSession } from '../../../shared/session/SessionProvider';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { PasswordField } from '../../../shared/ui/TextField';
import { TextLink } from '../../../shared/ui/TextLink';
import { resetPassword } from '../api/auth';
import { useAuthContext } from '../lib/arrival';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { forgetResetToken, isPresentLink, type ResetLink, useResetLink } from '../lib/resetLink';
import { newPasswordSchema } from '../schemas/schemas';
import { PASSWORD_HINT, PASSWORD_REFUSED } from '../../../shared/lib/passwordTexts';

/** SF-16. The token is already out of the address when this page is drawn (resetLink.ts). */
export function ResetPasswordPage() {
  // Another link that is opened in this tab starts the page anew.
  const link = useResetLink();
  return <ResetPassword key={link.number} opened={link} />;
}

type Step = 'form' | 'invalid' | 'done';

function ResetPassword({ opened }: { opened: ResetLink }) {
  // The link of this page from its first to its last moment, also after the token was forgotten elsewhere. Only reads it: React
  // calls this twice in development, so taking the token away here would lose it.
  const [link] = useState(opened);
  const [step, setStep] = useState<Step>(link.token === undefined ? 'invalid' : 'form');
  const [hasTried, setHasTried] = useState(false);
  const { setArrival } = useAuthContext();
  const navigate = useNavigate();
  const coordinator = useCoordinator();

  useEffect(() => {
    setArrival(undefined);
  }, [setArrival]);

  if (step === 'form') {
    return (
      <NewPasswordForm
        link={link}
        onInvalid={() => {
          setHasTried(true);
          setStep('invalid');
        }}
        onDone={() => {
          if (coordinator.present?.status === 'anonymous') {
            setArrival({ reason: 'password-reset' });
            void navigate('/login', { replace: true });
          } else {
            setStep('done');
          }
        }}
      />
    );
  }
  return step === 'invalid' ? <InvalidLink takeFocus={hasTried} /> : <Done />;
}

interface NewPasswordFormProps {
  link: ResetLink;
  onInvalid: () => void;
  onDone: () => void;
}

function NewPasswordForm({ link, onInvalid, onDone }: NewPasswordFormProps) {
  const coordinator = useCoordinator();
  const { run, failure } = useAction();
  const form = useForm({
    resolver: zodResolver(newPasswordSchema),
    defaultValues: { newPassword: '' },
  });
  const busy = form.formState.isSubmitting;
  const isUnclear = failure?.error instanceof ApiError && failure.error.kind !== 'problem';

  const submit = form.handleSubmit(({ newPassword }) =>
    run(
      async () => {
        const token = link.token ?? '';
        await coordinator.change((send) => send(resetPassword({ token, newPassword })));
        // The password of this account is changed, but the person is already somewhere else.
        if (!isPresentLink(link)) return;
        forgetResetToken();
        form.reset();
        onDone();
      },
      (error) => {
        if (!isPresentLink(link)) return true;
        if (hasCode(error, 'RESET_LINK_INVALID')) {
          forgetResetToken();
          onInvalid();
          return true;
        }
        return showFieldErrors(form, error, { newPassword: PASSWORD_REFUSED });
      },
    ),
  );

  return (
    <>
      <title>Đặt mật khẩu mới · CUN</title>
      <PageHeading>Đặt mật khẩu mới</PageHeading>
      <p className="text-text-muted">Bạn sẽ bị đăng xuất khỏi mọi thiết bị.</p>
      <FailureAlert
        failure={failure}
        text={
          isUnclear
            ? 'Chưa rõ mật khẩu đã được đổi hay chưa. Hãy thử lại, hoặc đăng nhập bằng mật khẩu mới.'
            : undefined
        }
      />
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <PasswordField
          label="Mật khẩu mới"
          hint={PASSWORD_HINT}
          autoComplete="new-password"
          {...field(form, 'newPassword')}
        />
        <Button type="submit" wide busy={busy}>
          {busy ? 'Đang lưu…' : 'Đặt mật khẩu'}
        </Button>
      </form>
    </>
  );
}

function InvalidLink({ takeFocus }: { takeFocus: boolean }) {
  const navigate = useNavigate();
  return (
    <>
      <title>Liên kết không còn dùng được · CUN</title>
      <PageHeading takeFocus={takeFocus}>Liên kết không còn dùng được</PageHeading>
      <Alert tone="error" title="Không đặt được mật khẩu" keepFocus>
        Liên kết đã được dùng, đã hết hạn, bị thay bằng liên kết mới hơn, hoặc trang đã được tải
        lại. Bạn có thể mở lại liên kết trong email, hoặc xin liên kết mới.
      </Alert>
      <Button wide onClick={() => void navigate('/forgot-password')}>
        Gửi liên kết mới
      </Button>
    </>
  );
}

/** Somebody is still logged in here, or that is unknown: the reset ends only the sessions of its own account. */
function Done() {
  const session = useSession();
  return (
    <>
      <title>Đã đổi mật khẩu · CUN</title>
      <PageHeading takeFocus>Đã đổi mật khẩu</PageHeading>
      {session.status === 'authenticated' ? (
        <>
          <Alert tone="success" title="Mật khẩu mới đã được lưu" keepFocus>
            Trình duyệt này đang đăng nhập bằng một tài khoản khác: {session.user.email}. Muốn dùng
            tài khoản vừa đổi mật khẩu, hãy đăng xuất trước.
          </Alert>
          <p className="text-center">
            <TextLink to="/account/profile">Tới tài khoản đang đăng nhập</TextLink>
          </p>
        </>
      ) : (
        <>
          <Alert tone="success" title="Mật khẩu mới đã được lưu" keepFocus>
            Hãy đăng nhập bằng mật khẩu mới.
          </Alert>
          <p className="text-center">
            <TextLink to="/login">Đăng nhập</TextLink>
          </p>
        </>
      )}
    </>
  );
}
