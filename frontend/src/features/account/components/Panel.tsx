import type { ReactNode } from 'react';

/** White box around one form. */
export function Panel({ children }: { children: ReactNode }) {
  return (
    <div className="grid gap-4 rounded-md border border-border bg-surface p-4 sm:p-6">
      {children}
    </div>
  );
}
