import { CircleAlert, CircleCheck, LoaderCircle } from 'lucide-react';

const tones = {
  loading: { Icon: LoaderCircle, icon: 'animate-spin text-text-muted', title: 'text-text' },
  success: { Icon: CircleCheck, icon: 'text-success', title: 'text-success-text' },
  error: { Icon: CircleAlert, icon: 'text-error', title: 'text-error-text' },
};

interface StatusMessageProps {
  tone: keyof typeof tones;
  title: string;
  children: string;
}

/**
 * Icon and text together, because status is never shown by colour alone.
 * Keep it mounted and change its props: screen readers announce changes, not new elements.
 */
export function StatusMessage({ tone, title, children }: StatusMessageProps) {
  const { Icon, icon, title: titleColor } = tones[tone];
  return (
    <div role="status" className="flex gap-3">
      <span className="flex h-6 shrink-0 items-center">
        <Icon aria-hidden size={20} strokeWidth={1.5} className={icon} />
      </span>
      <div>
        <p className={`text-h3 ${titleColor}`}>{title}</p>
        <p className="mt-1 text-text-muted">{children}</p>
      </div>
    </div>
  );
}
