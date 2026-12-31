import { zodResolver } from '@hookform/resolvers/zod';
import { type ReactNode, useState } from 'react';
import { useForm } from 'react-hook-form';
import type { AddressRequest } from '../../../shared/api/generated/types.gen';
import { isUnclear } from '../../../shared/api/client';
import { field, showFieldErrors, useAction } from '../../../shared/lib/form';
import { Button, ButtonLink } from '../../../shared/ui/Button';
import { Checkbox } from '../../../shared/ui/Checkbox';
import { FailureAlert } from '../../../shared/ui/FailureAlert';
import { TextField } from '../../../shared/ui/TextField';
import { TextLink } from '../../../shared/ui/TextLink';
import { LIST } from '../lib/addresses';
import { plainPhone } from '../lib/phone';
import { addressSchema, type AddressValues } from '../schemas/schemas';
import { Panel } from './Panel';

interface AddressFormProps {
  initial: AddressValues;
  /** Why this address is the default whatever the person chooses. */
  alwaysDefault?: string | undefined;
  /** Above the fields. */
  children?: ReactNode;
  /** Calls `onSend` immediately before the change is sent: a failure before that is certainly none of the change. */
  save: (address: Required<AddressRequest>, onSend: () => void) => Promise<void>;
  /** Failures that the page explains itself. */
  handled: (error: unknown) => boolean;
}

export function AddressForm({ initial, alwaysDefault, children, save, handled }: AddressFormProps) {
  const { run, failure } = useAction();
  const [isSent, setSent] = useState(false);
  const form = useForm({ resolver: zodResolver(addressSchema), defaultValues: initial });
  const busy = form.formState.isSubmitting;

  const submit = form.handleSubmit((values) => {
    setSent(false);
    return run(
      () =>
        save(
          {
            recipient: values.recipient.trim(),
            phone: plainPhone(values.phone),
            province: values.province.trim(),
            ward: values.ward.trim(),
            street: values.street.trim(),
            isDefault: alwaysDefault !== undefined || values.isDefault,
          },
          () => {
            setSent(true);
          },
        ),
      (error) =>
        handled(error) ||
        showFieldErrors(form, error, {
          recipient: 'Hãy kiểm tra lại tên người nhận.',
          phone: 'Hãy kiểm tra lại số điện thoại.',
          province: 'Hãy kiểm tra lại tỉnh hoặc thành phố.',
          ward: 'Hãy kiểm tra lại xã, phường hoặc đặc khu.',
          street: 'Hãy kiểm tra lại số nhà, đường hoặc thôn.',
        }),
    );
  });

  const mayBeSaved = isSent && isUnclear(failure?.error);
  return (
    <Panel>
      {children}
      <FailureAlert
        failure={failure}
        text={
          mayBeSaved ? 'Chưa rõ địa chỉ đã được lưu hay chưa. Trước khi lưu lại, hãy' : undefined
        }
      >
        {mayBeSaved && (
          <>
            <TextLink to={LIST}>xem danh sách địa chỉ</TextLink>.
          </>
        )}
      </FailureAlert>
      <form noValidate onSubmit={(event) => void submit(event)} className="grid gap-4">
        <TextField label="Người nhận" autoComplete="name" {...field(form, 'recipient')} />
        <TextField label="Số điện thoại" type="tel" autoComplete="tel" {...field(form, 'phone')} />
        <TextField
          label="Tỉnh / Thành phố"
          autoComplete="address-level1"
          {...field(form, 'province')}
        />
        <TextField
          label="Xã / Phường / Đặc khu"
          hint="Dùng tên hiện nay. Không còn cấp quận, huyện."
          autoComplete="address-level2"
          {...field(form, 'ward')}
        />
        <TextField
          label="Số nhà, đường, thôn"
          autoComplete="street-address"
          {...field(form, 'street')}
        />
        {alwaysDefault === undefined ? (
          <Checkbox label="Đặt làm địa chỉ mặc định" {...form.register('isDefault')} />
        ) : (
          <Checkbox label="Đặt làm địa chỉ mặc định" checked disabled hint={alwaysDefault} />
        )}
        <div className="flex flex-wrap gap-3">
          <Button type="submit" busy={busy}>
            {busy ? 'Đang lưu…' : 'Lưu địa chỉ'}
          </Button>
          <ButtonLink to={LIST} variant="outline">
            Huỷ
          </ButtonLink>
        </div>
      </form>
    </Panel>
  );
}
