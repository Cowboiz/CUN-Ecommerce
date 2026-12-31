import { useState } from 'react';
import { hasCode, isUnclear } from '../../../shared/api/client';
import { useAccount } from '../../../shared/session/account';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { FormSkeleton } from '../../../shared/ui/Skeleton';
import { TextLink } from '../../../shared/ui/TextLink';
import { addAddress } from '../api/account';
import { AddressForm } from '../components/AddressForm';
import { NotLoaded } from '../components/NotLoaded';
import { LIST, MAX_ADDRESSES, useAddresses } from '../lib/addresses';
import { useLeave } from '../lib/useLeave';

const EMPTY = { recipient: '', phone: '', province: '', ward: '', street: '', isDefault: false };

/** SF-12, a new address. */
export function NewAddressPage() {
  const { data: addresses, error, isFetching, refetch } = useAddresses();
  const { send } = useAccount();
  const { leave, forget } = useLeave();
  /** How many there were when the form appeared. It stays then, even if the list is read again. */
  const [existing, setExisting] = useState<number>();
  if (existing === undefined && addresses) setExisting(addresses.length);

  return (
    <div className="grid gap-4">
      <title>Thêm địa chỉ · CUN</title>
      <PageHeading>Thêm địa chỉ</PageHeading>
      {existing !== undefined ? (
        existing >= MAX_ADDRESSES ? (
          <p>
            Bạn đã có {MAX_ADDRESSES} địa chỉ, là số tối đa. Hãy xoá một địa chỉ trong{' '}
            <TextLink to={LIST}>danh sách</TextLink> trước.
          </p>
        ) : (
          <AddressForm
            initial={EMPTY}
            alwaysDefault={existing === 0 ? 'Địa chỉ đầu tiên luôn là mặc định.' : undefined}
            save={async (address, onSend) => {
              const { id } = await send((csrfToken) => {
                onSend();
                return addAddress(address)(csrfToken);
              });
              leave({ result: 'saved', id });
            }}
            handled={(reason) => {
              // The list must not show the state of before.
              if (isUnclear(reason) || hasCode(reason, 'ADDRESS_LIMIT_REACHED')) forget();
              return false;
            }}
          />
        )
      ) : error ? (
        <NotLoaded error={error} busy={isFetching} onRetry={() => void refetch()} />
      ) : (
        <FormSkeleton />
      )}
    </div>
  );
}
