import { MapPin } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import type { Address } from '../../../shared/api/generated/types.gen';
import { hasCode, isUnclear } from '../../../shared/api/client';
import { useAction } from '../../../shared/lib/form';
import { useAccount } from '../../../shared/session/account';
import { Alert } from '../../../shared/ui/Alert';
import { ButtonLink } from '../../../shared/ui/Button';
import { ConfirmDialog } from '../../../shared/ui/ConfirmDialog';
import { EmptyState } from '../../../shared/ui/EmptyState';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { FormSkeleton } from '../../../shared/ui/Skeleton';
import { deleteAddress } from '../api/account';
import { AddressCard } from '../components/AddressCard';
import { NotLoaded } from '../components/NotLoaded';
import {
  LIST,
  MAX_ADDRESSES,
  type Notice,
  useAddresses,
  useAddressesContext,
  useForgetAddresses,
} from '../lib/addresses';

const notices = {
  saved: { tone: 'success', title: 'Đã lưu địa chỉ' },
  deleted: { tone: 'success', title: 'Đã xoá địa chỉ' },
  gone: { tone: 'warning', title: 'Địa chỉ này không còn' },
} as const satisfies Record<Notice['result'], object>;

/** SF-12, the list. */
export function AddressListPage() {
  const { data: addresses, error, isFetching, refetch } = useAddresses();
  const { send } = useAccount();
  const { run, failure, isShown } = useAction();
  const forget = useForgetAddresses();
  const { notice, setNotice } = useAddressesContext();
  const [asked, setAsked] = useState<Address>();
  const [busy, setBusy] = useState(false);
  /** Changes when a card has gone, and its button with it. Then the heading takes the focus. */
  const [round, setRound] = useState(0);
  /** The list is also read again later, for example after a new session. That must not take the focus once more. */
  const shown = useRef<Notice>(undefined);

  function finish(result: 'deleted' | 'gone') {
    setNotice({ result });
    setRound((before) => before + 1);
  }

  async function remove(id: string) {
    setBusy(true);
    await run(
      async () => {
        await send(deleteAddress(id));
        forget();
        if (isShown()) finish('deleted');
      },
      (reason) => {
        if (!hasCode(reason, 'NOT_FOUND') && !isUnclear(reason)) return false;
        // Shows what is really there.
        forget();
        if (isUnclear(reason)) return false;
        finish('gone');
        return true;
      },
    );
    setBusy(false);
    setAsked(undefined);
  }

  return (
    <div className="grid gap-4">
      <title>Địa chỉ · CUN</title>
      <div className="flex flex-wrap items-center justify-between gap-3">
        <PageHeading key={round} takeFocus={round > 0}>
          Địa chỉ
        </PageHeading>
        {addresses && addresses.length > 0 && addresses.length < MAX_ADDRESSES && (
          <ButtonLink to={`${LIST}/new`}>Thêm địa chỉ</ButtonLink>
        )}
      </div>
      {notice && (
        // The heading or the saved card gets the focus.
        <Alert key={round} {...notices[notice.result]} keepFocus />
      )}
      <FailureAlert
        failure={failure}
        text={
          isUnclear(failure?.error)
            ? 'Chưa rõ địa chỉ đã được xoá hay chưa. Danh sách bên dưới được tải lại từ máy chủ.'
            : undefined
        }
      />
      {addresses ? (
        <Content
          addresses={addresses}
          savedId={notice?.result === 'saved' ? notice.id : undefined}
          onSavedShown={() => {
            const isFirst = shown.current !== notice;
            shown.current = notice;
            return isFirst;
          }}
          onDelete={(address) => {
            setNotice(undefined);
            setAsked(address);
          }}
        />
      ) : error ? (
        <NotLoaded error={error} busy={isFetching} onRetry={() => void refetch()} />
      ) : (
        <FormSkeleton />
      )}
      {asked && (
        <ConfirmDialog
          title="Xoá địa chỉ này?"
          keep="Giữ lại"
          confirm="Xoá địa chỉ"
          confirming="Đang xoá…"
          busy={busy}
          onConfirm={() => void remove(asked.id)}
          onClose={() => {
            setAsked(undefined);
          }}
        >
          <p>
            {asked.recipient}, {asked.street}.
            {asked.isDefault && ' Sau khi xoá, bạn không còn địa chỉ mặc định.'}
          </p>
        </ConfirmDialog>
      )}
    </div>
  );
}

function Content({
  addresses,
  savedId,
  onSavedShown,
  onDelete,
}: {
  addresses: Address[];
  savedId: string | undefined;
  /** Whether it is shown for the first time. */
  onSavedShown: () => boolean;
  onDelete: (address: Address) => void;
}) {
  const saved = useRef<HTMLLIElement>(null);
  useEffect(() => {
    if (saved.current && onSavedShown()) saved.current.focus();
    // eslint-disable-next-line react-hooks/exhaustive-deps -- only for another card, whatever the present function is
  }, [savedId]);

  if (addresses.length === 0) {
    return (
      <EmptyState
        Icon={MapPin}
        title="Chưa có địa chỉ nào"
        text="Thêm địa chỉ để đặt hàng nhanh hơn."
      >
        <ButtonLink to={`${LIST}/new`}>Thêm địa chỉ</ButtonLink>
      </EmptyState>
    );
  }
  return (
    <>
      {addresses.length >= MAX_ADDRESSES && (
        <p className="text-text-muted">
          Bạn đã có {MAX_ADDRESSES} địa chỉ, là số tối đa. Hãy xoá một địa chỉ để thêm địa chỉ mới.
        </p>
      )}
      {!addresses.some(({ isDefault }) => isDefault) && (
        <p className="rounded-md bg-warning-surface px-4 py-3 text-warning-text">
          Hãy chọn địa chỉ mặc định.
        </p>
      )}
      <ul className="grid gap-4">
        {addresses.map((address) => (
          <AddressCard
            key={address.id}
            ref={address.id === savedId ? saved : undefined}
            address={address}
            onDelete={() => {
              onDelete(address);
            }}
          />
        ))}
      </ul>
    </>
  );
}
