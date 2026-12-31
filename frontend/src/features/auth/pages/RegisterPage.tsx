import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect } from 'react';
import { useForm } from 'react-hook-form';
import { useNavigate, useSearchParams } from 'react-router';
import { ApiError, hasCode } from '../../../shared/api/client';
import { useCoordinator } from '../../../shared/session/SessionProvider';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { PasswordField, TextField } from '../../../shared/ui/TextField';
import { TextLink } from '../../../shared/ui/TextLink';
import { login, register } from '../api/auth';
import { useAuthContext } from '../lib/arrival';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { nextParameter } from '../lib/returnPath';
import { registerSchema } from '../schemas/schemas';
import { PASSWORD_HINT, PASSWORD_REFUSED } from '../../../shared/lib/passwordTexts';

/** SF-14. Creates the account and logs in with the same data, as one piece of work for all tabs. */
export function RegisterPage() {
  const coordinator = useCoordinator();
  const navigate = useNavigate();
  const { setArrival } = useAuthContext();
  const [parameters] = useSearchParams();
  const { run, failure } = useAction();
  const form = useForm({
    resolver: zodResolver(registerSchema),
    defaultValues: { displayName: '', email: '', password: '' },
  });
  const busy = form.formState.isSubmitting;
  const loginAddress = `/login${nextParameter(parameters.get('next'))}`;
  const isUnclear = failure?.error instanceof ApiError && failure.error.kind !== 'problem';

  useEffect(() => {
    setArrival(undefined);
  }, [setArrival]);

  const submit = form.handleSubmit((values) => {
    const { password } = values;
    const email = values.email.trim();
    const progress = { registered: false };
    return run(
      () =>
        coordinator.change(async (send) => {
          await send(register({ displayName: values.displayName.trim(), email, password }));
          progress.registered = true;
          await send(login({ email, password }));
        }),
      (error) => {
        if (progress.registered) {
          // The account exists. Only the login is missing.
          setArrival({ reason: 'registered', email });
          void navigate(loginAddress);
          return true;
        }
        if (hasCode(error, 'EMAIL_TAKEN')) {
          form.setError(
            'email',
            { type: 'taken', message: 'Email này đã có tài khoản.' },
            { shouldFocus: true },
          );
          return true;
        }
        return showFieldErrors(form, error, {
          displayName: 'Hãy kiểm tra lại tên hiển thị.',
          email: 'Hãy kiểm tra lại email.',
          password: PASSWORD_REFUSED,
        });
      },
    );
  });

  return (
    <>
      <title>Tạo tài khoản · CUN</title>
      <PageHeading>Tạo tài khoản</PageHeading>
      <p className="text-text-muted">Một tài khoản để mua hàng, và để mở shop sau này.</p>
      <FailureAlert
        failure={failure}
        text={
          isUnclear
            ? 'Chưa rõ tài khoản đã được tạo hay chưa. Hãy thử đăng nhập trước khi đăng ký lại.'
            : undefined
        }
      />
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <TextField label="Tên hiển thị" autoComplete="name" {...field(form, 'displayName')} />
        <TextField
          label="Email"
          type="email"
          autoComplete="email"
          {...field(form, 'email')}
          errorAction={
            form.formState.errors.email?.type === 'taken' && (
              <TextLink to={loginAddress}>Đăng nhập</TextLink>
            )
          }
        />
        <PasswordField
          label="Mật khẩu"
          hint={PASSWORD_HINT}
          autoComplete="new-password"
          {...field(form, 'password')}
        />
        <Button type="submit" wide busy={busy}>
          {busy ? 'Đang tạo tài khoản…' : 'Tạo tài khoản'}
        </Button>
      </form>
      <p className="text-center">
        Đã có tài khoản? <TextLink to={loginAddress}>Đăng nhập</TextLink>
      </p>
    </>
  );
}
