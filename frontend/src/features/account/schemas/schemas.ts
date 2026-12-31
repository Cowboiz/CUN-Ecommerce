import { displayName, line, newPassword, presentPassword, text } from '../../../shared/lib/fields';
import { z } from '../../../shared/lib/zod';
import { plainPhone } from '../lib/phone';

export const profileSchema = z.object({ displayName });

export const passwordSchema = z.object({ currentPassword: presentPassword, newPassword });

// The pattern of AddressRequest.java and of the table: 10 digits for a mobile, 11 for a fixed line.
const PHONE = /^0([35789][0-9]{8}|2[0-9]{9})$/;
const phone = text((value) => {
  if (value.trim() === '') return 'Hãy nhập số điện thoại.';
  return PHONE.test(plainPhone(value))
    ? undefined
    : 'Hãy nhập số di động 10 chữ số, ví dụ 0912345678, hoặc số bàn 11 chữ số bắt đầu bằng 02.';
});

const part = (missing: string, max: number) =>
  line(missing, max, `Tối đa ${max.toString()} ký tự và không có ký tự điều khiển.`);

export const addressSchema = z.object({
  recipient: part('Hãy nhập tên người nhận.', 100),
  phone,
  province: part('Hãy nhập tỉnh hoặc thành phố.', 100),
  ward: part('Hãy nhập xã, phường hoặc đặc khu.', 100),
  street: part('Hãy nhập số nhà, đường hoặc thôn.', 200),
  isDefault: z.boolean(),
});

export type AddressValues = z.infer<typeof addressSchema>;
