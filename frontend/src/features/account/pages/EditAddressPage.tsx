import { useEffect, useState } from 'react';
import { useParams, useSearchParams } from 'react-router';
import { hasCode, isUnclear } from '../../../shared/api/client';
import type { Address } from '../../../shared/api/generated/types.gen';
import { useAccount } from '../../../shared/session/account';
import { Alert } from '../../../shared/ui/Alert';
import { Button } from '../../../shared/ui/Button';
import { PageHeading } from '../../../shared/ui/PageHeading';
import { FormSkeleton } from '../../../shared/ui/Skeleton';
import { getAddresses, replaceAddress } from '../api/account';
import { AddressForm } from '../components/AddressForm';
import { NotLoaded } from '../components/NotLoaded';
import { isSameAddress, useAddresses } from '../lib/addresses';
import { useLeave } from '../lib/useLeave';

/** SF-12, an existing address. There is no request for a single one, so it is looked up in the list. */
export function EditAddressPage() {
  const { id } = useParams();
  // Another address in the same place starts anew.
  return <Edit key={id} id={id ?? ''} />;
}

function Edit({ id }: { id: string }) {
  const { data: addresses, error, isFetching, refetch } = useAddresses();
  const { send, read } = useAccount();
  const { leave, forget } = useLeave();
  const [parameters] = useSearchParams();
  /** As the form has shown it. Only in memory. It stays when the list is read again, so that a change of it is noticed. */
  const [original, setOriginal] = useState<Address>();
  const [changed, setChanged] = useState<Address>();
  /** A new form for each loaded state. */
  const [round, setRound] = useState(0);

  const found = addresses?.find((address) => address.id === id);
  if (!original && found) setOriginal(found);
  // Missing and not of this account are the same, as in the backend.
  const isMissing = !original && addresses !== undefined && !found;
  useEffect(() => {
    if (isMissing) leave({ result: 'gone' });
    // eslint-disable-next-line react-hooks/exhaustive-deps -- once, whatever the present functions are
  }, [isMissing]);

  async function save(
    address: Omit<Address, 'id'>,
    before: Address,
    onSend: () => void,
  ): Promise<void> {
    setChanged(undefined);
    // PUT replaces everything, so an older form would undo what was changed meanwhile. The API cannot check that itself: a
    // change between this reading and the request is still lost (docs/API_CONTRACT.md).
    const now = (await read(getAddresses)).find((other) => other.id === id);
    if (!now) {
      leave({ result: 'gone' });
      return;
    }
    if (!isSameAddress(now, before)) {
      setChanged(now);
      return;
    }
    await send((csrfToken) => {
      onSend();
      return replaceAddress(id, address)(csrfToken);
    });
    leave({ result: 'saved', id });
  }

  return (
    <div className="grid gap-4">
      <title>Sửa địa chỉ · CUN</title>
      <PageHeading>Sửa địa chỉ</PageHeading>
      {original ? (
        <AddressForm
          key={round}
          initial={{ ...original, isDefault: original.isDefault || parameters.has('default') }}
          alwaysDefault={
            original.isDefault
              ? 'Đây là địa chỉ mặc định. Muốn đổi, hãy đặt một địa chỉ khác làm mặc định.'
              : undefined
          }
          save={(address, onSend) => save(address, original, onSend)}
          handled={(reason) => {
            if (hasCode(reason, 'NOT_FOUND')) {
              leave({ result: 'gone' });
              return true;
            }
            if (isUnclear(reason)) forget();
            return false;
          }}
        >
          {changed && (
            <Alert tone="warning" title="Địa chỉ này vừa được thay đổi ở nơi khác">
              <p>Chưa có gì được lưu. Hãy tải lại để xem bản mới; những gì bạn vừa nhập sẽ mất.</p>
              <div className="mt-2">
                <Button
                  variant="outline"
                  onClick={() => {
                    setOriginal(changed);
                    setChanged(undefined);
                    setRound(round + 1);
                  }}
                >
                  Tải lại địa chỉ
                </Button>
              </div>
            </Alert>
          )}
        </AddressForm>
      ) : error ? (
        <NotLoaded error={error} busy={isFetching} onRetry={() => void refetch()} />
      ) : (
        <FormSkeleton />
      )}
    </div>
  );
}
