import type { LucideIcon } from 'lucide-react';
import type { ReactNode } from 'react';

interface EmptyStateProps {
  Icon: LucideIcon;
  title: string;
  text: string;
  /** What to do about it. */
  children: ReactNode;
  /** Announced, because it replaces what was asked for. */
  isError?: boolean;
}

/** In place of content: there is none yet, or it could not be read. The two must never look the same. */
export function EmptyState({ Icon, title, text, children, isError = false }: EmptyStateProps) {
  return (
    <div
      role={isError ? 'alert' : undefined}
      className="grid justify-items-center gap-2 px-4 py-12 text-center"
    >
      <Icon aria-hidden size={20} strokeWidth={1.5} />
      <p className="font-semibold">{title}</p>
      <p className="text-text-muted">{text}</p>
      <div className="mt-2 grid justify-items-center gap-2">{children}</div>
    </div>
  );
}
