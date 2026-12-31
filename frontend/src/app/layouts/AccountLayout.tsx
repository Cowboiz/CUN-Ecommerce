import { NavLink, Outlet } from 'react-router';
import { AccountMenu } from '../../features/auth/components/AccountMenu';
import { useSession } from '../../shared/session/SessionProvider';
import { PageLayout } from './PageLayout';

const pages = [
  { to: '/account/profile', name: 'Hồ sơ' },
  { to: '/account/addresses', name: 'Địa chỉ' },
];

/** Pages of an account: tabs above the content on small screens, a list beside it from 1024 pixels. */
export function AccountLayout() {
  const session = useSession();
  const user = session.status === 'authenticated' ? session.user : undefined;
  return (
    <PageLayout width="full" menu={user && <AccountMenu key={user.id} user={user} />}>
      <div className="grid gap-6 lg:flex lg:gap-12">
        {user && (
          <nav aria-label="Tài khoản" className="lg:w-1/5">
            <ul className="flex border-b border-border lg:grid lg:border-b-0">
              {pages.map(({ to, name }) => (
                <li key={to}>
                  <NavLink
                    to={to}
                    className={({ isActive }) =>
                      `flex min-h-touch items-center border-b-3 px-3 lg:border-b-0 lg:border-l-3 ${isActive ? 'border-brand font-semibold' : 'border-transparent'}`
                    }
                  >
                    {name}
                  </NavLink>
                </li>
              ))}
            </ul>
          </nav>
        )}
        <div className="w-full max-w-(--breakpoint-sm) min-w-0">
          <Outlet />
        </div>
      </div>
    </PageLayout>
  );
}
