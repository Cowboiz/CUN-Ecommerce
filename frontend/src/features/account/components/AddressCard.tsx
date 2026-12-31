import type { ReactNode, Ref } from 'react';
import { Link } from 'react-router';
import type { Address } from '../../../shared/api/generated/types.gen';
import { LIST } from '../lib/addresses';
import { readablePhone } from '../lib/phone';

const action =
  'inline-flex min-h-touch min-w-touch cursor-pointer items-center font-medium underline underline-offset-4';

export function AddressCard({
  address,
  onDelete,
  ref,
}: {
  address: Address;
  onDelete: () => void;
  ref: Ref<HTMLLIElement> | undefined;
}) {
  const { id, recipient, phone, street, ward, province, isDefault } = address;
  // "Sửa" alone would sound the same on every card. The visible word stays first, so that it also works by voice.
  const about = ` địa chỉ của ${recipient}, ${street}`;
  return (
    <li
      ref={ref}
      tabIndex={-1}
      className="rounded-md border border-border bg-surface px-4 pt-4 pb-2 wrap-anywhere sm:px-6"
    >
      <p>
        <strong className="font-semibold">{recipient}</strong>{' '}
        {isDefault && (
          <span className="ml-1 rounded-sm bg-surface-muted px-2 py-1 text-caption text-text-on-muted">
            Mặc định
          </span>
        )}
      </p>
      <p className="tabular-nums">{readablePhone(phone)}</p>
      <p>{street}</p>
      <p>
        {ward}, {province}
      </p>
      <div className="mt-1 flex flex-wrap gap-x-6">
        <Action to={`${LIST}/${id}/edit`} label={`Sửa${about}`}>
          Sửa
        </Action>
        {!isDefault && (
          <Action to={`${LIST}/${id}/edit?default`} label={`Đặt làm mặc định${about}`}>
            Đặt làm mặc định
          </Action>
        )}
        <button
          type="button"
          aria-label={`Xoá${about}`}
          onClick={onDelete}
          className={`${action} text-error-text`}
        >
          Xoá
        </button>
      </div>
    </li>
  );
}

function Action({ to, label, children }: { to: string; label: string; children: ReactNode }) {
  return (
    <Link to={to} aria-label={label} className={action}>
      {children}
    </Link>
  );
}
