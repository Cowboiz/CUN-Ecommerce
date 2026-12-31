import { zodResolver } from '@hookform/resolvers/zod';
import { useForm } from 'react-hook-form';
import { useSearchParams } from 'react-router';
import { ApiError, hasCode } from '../../../shared/api/client';
import { useCoordinator, useSession } from '../../../shared/session/SessionProvider';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { PasswordField, TextField } from '../../../shared/ui/TextField';
import { TextLink } from '../../../shared/ui/TextLink';
import { login } from '../api/auth';
import { type Arrival, useAuthContext } from '../lib/arrival';
import { PasswordChangeNotice } from '../components/guards';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { nextParameter } from '../lib/returnPath';
import { loginSchema } from '../schemas/schemas';

/** SF-13. The page does not leave by itself: GuestOnly does, when the session says that somebody is logged in. */
export function LoginPage() {
  const coordinator = useCoordinator();
  const { arrival } = useAuthContext();
  const session = useSession();
  const passwordChange = 'passwordChange' in session ? session.passwordChange : undefined;
  const [parameters] = useSearchParams();
  const { run, failure } = useAction();
  const form = useForm({
    resolver: zodResolver(loginSchema),
    defaultValues: {
      email: arrival?.reason === 'registered' ? arrival.email : '',
      password: '',
    },
  });
  const busy = form.formState.isSubmitting;
  const code = failure?.error instanceof ApiError ? failure.error.code : undefined;

  const submit = form.handleSubmit(({ email, password }) =>
    run(
      () =>
        coordinator.change(async (send) => {
          await send(login({ email: email.trim(), password }));
        }),
      (error) => {
        if (hasCode(error, 'INVALID_CREDENTIALS')) {
          form.setValue('password', '');
          form.setFocus('password');
        }
        return showFieldErrors(form, error, {
          email: 'Hãy kiểm tra lại email.',
          password: 'Mật khẩu này không hợp lệ.',
        });
      },
    ),
  );

  return (
    <>
      <title>Đăng nhập · CUN</title>
      <PageHeading>Đăng nhập</PageHeading>
      {!failure && arrival && <Welcome arrival={arrival} />}
      {!failure && !arrival && passwordChange && <PasswordChangeNotice result={passwordChange} />}
      <FailureAlert failure={failure} keepFocus={code === 'INVALID_CREDENTIALS'}>
        {code === 'RATE_LIMITED' && (
          <>
            Bạn cũng có thể <TextLink to="/forgot-password">đặt lại mật khẩu</TextLink>.
          </>
        )}
      </FailureAlert>
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <TextField label="Email" type="email" autoComplete="username" {...field(form, 'email')} />
        <PasswordField
          label="Mật khẩu"
          autoComplete="current-password"
          {...field(form, 'password')}
        />
        <p className="text-right">
          <TextLink to="/forgot-password">Quên mật khẩu?</TextLink>
        </p>
        <Button type="submit" wide busy={busy}>
          {busy ? 'Đang đăng nhập…' : 'Đăng nhập'}
        </Button>
      </form>
      <p className="text-center">
        Chưa có tài khoản?{' '}
        <TextLink to={`/register${nextParameter(parameters.get('next'))}`}>Đăng ký</TextLink>
      </p>
    </>
  );
}

function Welcome({ arrival }: { arrival: Arrival }) {
  return arrival.reason === 'registered' ? (
    <Alert tone="success" title="Đã tạo tài khoản" keepFocus>
      Chưa đăng nhập được tự động. Hãy đăng nhập bằng mật khẩu vừa đặt.
    </Alert>
  ) : (
    <Alert tone="success" title="Đã đổi mật khẩu" keepFocus>
      Hãy đăng nhập bằng mật khẩu mới.
    </Alert>
  );
}
