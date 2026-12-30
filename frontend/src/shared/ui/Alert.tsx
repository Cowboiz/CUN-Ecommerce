import { CircleAlert, CircleCheck } from 'lucide-react';
import { type ReactNode, useEffect, useRef } from 'react';

const tones = {
  success: { Icon: CircleCheck, box: 'bg-success-surface', title: 'text-success-text' },
  warning: { Icon: CircleAlert, box: 'bg-warning-surface', title: 'text-warning-text' },
  error: { Icon: CircleAlert, box: 'bg-error-surface', title: 'text-error-text' },
};

interface AlertProps {
  tone: keyof typeof tones;
  title: string;
  children?: ReactNode;
  /** Only when something else must get the focus, such as the field to correct. */
  keepFocus?: boolean;
}

/** Result of an action, above the form. It gets the focus when it appears. For the same text again, give it a new "key". */
export function Alert({ tone, title, children, keepFocus = false }: AlertProps) {
  const box = useRef<HTMLDivElement>(null);
  const { Icon, box: background, title: color } = tones[tone];
  useEffect(() => {
    if (!keepFocus) box.current?.focus();
  }, [keepFocus]);
  return (
    <div
      ref={box}
      role={tone === 'success' ? 'status' : 'alert'}
      tabIndex={-1}
      className={`flex gap-3 rounded-md px-4 py-3 ${background}`}
    >
      <span className={`flex h-6 shrink-0 items-center ${color}`}>
        <Icon aria-hidden size={20} strokeWidth={1.5} />
      </span>
      <div className="min-w-0 wrap-anywhere">
        <p className={`font-semibold ${color}`}>{title}</p>
        {children}
      </div>
    </div>
  );
}
