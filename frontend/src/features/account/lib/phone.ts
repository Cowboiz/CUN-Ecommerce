/** The normal form of the backend (AddressRequest.java): without spaces and dots, and with 0 instead of +84. */
export function plainPhone(typed: string): string {
  return typed.replace(/[\p{Zs}.]/gu, '').replace(/^\+84/, '0');
}

/** For reading: 091 234 5678 or 024 1234 5678. */
export function readablePhone(phone: string): string {
  return phone.replace(/^(\d{3})(\d{3,4})(\d{4})$/, '$1 $2 $3');
}
