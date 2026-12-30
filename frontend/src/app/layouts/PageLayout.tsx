import type { ReactNode } from 'react';
import { Link } from 'react-router';

/** Frame of the technical pages. Storefront, Seller Center and Admin get their own layouts. */
export function PageLayout({
  children,
  narrow = false,
}: {
  children: ReactNode;
  /** For one form, such as the login. */
  narrow?: boolean;
}) {
  return (
    <>
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex max-w-storefront px-4 sm:px-6">
          <Link
            to="/"
            aria-label="CUN, trang chủ"
            className="flex min-h-16 items-center gap-1 text-h2 font-bold"
          >
            CUN
            <span aria-hidden className="size-2 rounded-sm bg-brand" />
          </Link>
        </div>
      </header>
      {narrow ? (
        <main className="px-4 py-8 sm:py-12">
          <div className="mx-auto grid max-w-form gap-4">{children}</div>
        </main>
      ) : (
        <main className="mx-auto max-w-(--breakpoint-sm) px-4 py-8 sm:px-6 sm:py-12">
          {children}
        </main>
      )}
    </>
  );
}
