import { ChevronDown, Menu } from 'lucide-react';
import { useEffect, useId, useRef, useState } from 'react';
import { Link } from 'react-router';
import type { User } from '../../../shared/api/generated/types.gen';
import { useAction } from '../../../shared/lib/form';
import { useCoordinator } from '../../../shared/session/SessionProvider';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { logout } from '../api/auth';

const entry =
  'flex min-h-touch w-full cursor-pointer items-center rounded-sm px-3 text-left hover:bg-surface-muted';

/**
 * In the header of the account pages. A button that shows and hides a list of links, not a "menu" in the sense of ARIA: that one
 * would need its own arrow keys and hide that these are links.
 */
export function AccountMenu({ user }: { user: User }) {
  const coordinator = useCoordinator();
  const { run, failure } = useAction();
  const [open, setOpen] = useState(false);
  const [busy, setBusy] = useState(false);
  const id = useId();
  const box = useRef<HTMLDivElement>(null);
  const button = useRef<HTMLButtonElement>(null);
  const close = () => {
    setOpen(false);
  };

  useEffect(() => {
    if (!open) return;
    const leave = (event: Event) => {
      if (event.target instanceof Node && !box.current?.contains(event.target)) setOpen(false);
    };
    document.addEventListener('pointerdown', leave);
    document.addEventListener('focusin', leave);
    return () => {
      document.removeEventListener('pointerdown', leave);
      document.removeEventListener('focusin', leave);
    };
  }, [open]);

  async function leave() {
    setBusy(true);
    await run(
      () => coordinator.change((send) => send(logout), { isLogout: true, account: user.id }),
      // What counts is the state afterwards: the session may have ended already, or without an answer.
      () => {
        if (coordinator.present?.status !== 'authenticated') return true;
        // Whoever has looked elsewhere meanwhile must still learn that the login goes on.
        setOpen(true);
        return false;
      },
    );
    setBusy(false);
  }

  return (
    <div
      ref={box}
      className="relative flex min-w-0 items-center"
      onKeyDown={(event) => {
        if (event.key !== 'Escape' || !open) return;
        close();
        button.current?.focus();
      }}
    >
      <button
        ref={button}
        type="button"
        aria-expanded={open}
        aria-controls={`${id}-list`}
        aria-label={`Tài khoản: ${user.displayName}`}
        onClick={() => {
          setOpen(!open);
        }}
        className="flex min-h-touch min-w-touch cursor-pointer items-center justify-center gap-2 rounded-sm px-2 font-medium"
      >
        <Menu aria-hidden size={20} strokeWidth={1.5} className="lg:hidden" />
        <span className="hidden max-w-form truncate lg:block">{user.displayName}</span>
        <ChevronDown aria-hidden size={20} strokeWidth={1.5} className="hidden shrink-0 lg:block" />
      </button>
      <div
        id={`${id}-list`}
        hidden={!open}
        className="absolute top-full right-0 z-1 w-max max-w-form min-w-full rounded-md border border-border bg-surface p-2 shadow-menu"
      >
        <FailureAlert failure={failure} />
        <ul>
          <li>
            <Link to="/account/profile" onClick={close} className={entry}>
              Hồ sơ
            </Link>
          </li>
          <li>
            <Link to="/account/addresses" onClick={close} className={entry}>
              Địa chỉ
            </Link>
          </li>
          <li>
            <button
              type="button"
              aria-disabled={busy}
              onClick={() => {
                if (!busy) void leave();
              }}
              className={`${entry} aria-disabled:cursor-progress`}
            >
              {busy ? 'Đang đăng xuất…' : 'Đăng xuất'}
            </button>
          </li>
        </ul>
      </div>
    </div>
  );
}
