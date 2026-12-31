import { zodResolver } from '@hookform/resolvers/zod';
import { useEffect, useState } from 'react';
import { useForm } from 'react-hook-form';
import { useCoordinator } from '../../../shared/session/SessionProvider';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { TextField } from '../../../shared/ui/TextField';
import { TextLink } from '../../../shared/ui/TextLink';
import { requestPasswordReset } from '../api/auth';
import { useAuthContext } from '../lib/arrival';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { forgotPasswordSchema } from '../schemas/schemas';

/** SF-15. The confirmation is the same for every address: the server does not say whether there is an account. */
export function ForgotPasswordPage() {
  const { setArrival } = useAuthContext();
  const [sentTo, setSentTo] = useState<string>();
  const [isRetry, setIsRetry] = useState(false);

  useEffect(() => {
    setArrival(undefined);
  }, [setArrival]);

  return (
    <>
      <title>Quên mật khẩu · CUN</title>
      {sentTo === undefined ? (
        <RequestForm isRetry={isRetry} onSent={setSentTo} />
      ) : (
        <>
          <PageHeading key="sent" takeFocus>
            Hãy kiểm tra email
          </PageHeading>
          <Alert tone="success" title="Đã nhận yêu cầu" keepFocus>
            Nếu {sentTo} có tài khoản, liên kết sẽ đến trong vài phút và dùng được trong 30 phút.
          </Alert>
          <p className="text-text-muted">Không thấy? Hãy xem thư rác, hoặc gửi lại sau ít phút.</p>
          <Button
            variant="outline"
            wide
            onClick={() => {
              setIsRetry(true);
              setSentTo(undefined);
            }}
          >
            Gửi lại hoặc dùng email khác
          </Button>
        </>
      )}
      <p className="text-center">
        <TextLink to="/login">Quay lại đăng nhập</TextLink>
      </p>
    </>
  );
}

function RequestForm({ isRetry, onSent }: { isRetry: boolean; onSent: (email: string) => void }) {
  const coordinator = useCoordinator();
  const { run, failure } = useAction();
  const form = useForm({
    resolver: zodResolver(forgotPasswordSchema),
    defaultValues: { email: '' },
  });
  const busy = form.formState.isSubmitting;

  const submit = form.handleSubmit((values) => {
    const email = values.email.trim();
    return run(
      async () => {
        await coordinator.send(requestPasswordReset({ email }));
        onSent(email);
      },
      (error) => showFieldErrors(form, error, { email: 'Hãy kiểm tra lại email.' }),
    );
  });

  return (
    <>
      <PageHeading key="form" takeFocus={isRetry}>
        Quên mật khẩu
      </PageHeading>
      <p className="text-text-muted">
        Nhập email của tài khoản. Chúng tôi sẽ gửi liên kết để đặt mật khẩu mới.
      </p>
      <FailureAlert failure={failure} />
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <TextField label="Email" type="email" autoComplete="username" {...field(form, 'email')} />
        <Button type="submit" wide busy={busy}>
          {busy ? 'Đang gửi…' : 'Gửi liên kết'}
        </Button>
      </form>
    </>
  );
}
