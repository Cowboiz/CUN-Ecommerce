import { useState } from 'react';
import { Outlet } from 'react-router';
import type { Arrival, AuthContext } from '../../features/auth/lib/arrival';
import { UNSUPPORTED } from '../../features/auth/lib/errorText';
import { useSession } from '../../shared/session/SessionProvider';
import { Alert } from '../../shared/ui/Alert';
import { PageLayout } from './PageLayout';

/** Login, registration and reset. Remembers what one of these pages has to tell the login page. */
export function AuthLayout() {
  const session = useSession();
  const [arrival, setArrival] = useState<Arrival>();
  return (
    <PageLayout narrow>
      {session.status === 'unsupported' ? (
        <Alert tone={UNSUPPORTED.tone} title={UNSUPPORTED.title}>
          {UNSUPPORTED.text}
        </Alert>
      ) : (
        <Outlet context={{ arrival, setArrival } satisfies AuthContext} />
      )}
    </PageLayout>
  );
}
