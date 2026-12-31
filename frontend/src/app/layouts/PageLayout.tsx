import type { ReactNode } from 'react';
import { Link } from 'react-router';

const widths = {
  /** For one form, such as the login. */
  form: 'grid max-w-form gap-4',
  text: 'max-w-(--breakpoint-sm)',
  /** For pages with their own columns. */
  full: 'max-w-storefront',
};

/** Frame of all pages so far. Storefront, Seller Center and Admin get their own layouts. */
export function PageLayout({
  children,
  width = 'text',
  menu,
}: {
  children: ReactNode;
  width?: keyof typeof widths;
  menu?: ReactNode;
}) {
  return (
    <>
      <header className="border-b border-border bg-surface">
        <div className="mx-auto flex max-w-storefront items-center justify-between gap-4 px-4 sm:px-6">
          <Link
            to="/"
            aria-label="CUN, trang chủ"
            className="flex min-h-16 items-center gap-1 text-h2 font-bold"
          >
            CUN
            <span aria-hidden className="size-2 rounded-sm bg-brand" />
          </Link>
          {menu}
        </div>
      </header>
      <main className="px-4 py-8 sm:px-6 sm:py-12">
        <div className={`mx-auto ${widths[width]}`}>{children}</div>
      </main>
    </>
  );
}
