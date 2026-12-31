import { LoaderCircle } from 'lucide-react';
import type { ComponentProps } from 'react';

const variants = {
  primary:
    'bg-action text-text-inverse hover:bg-action-hover aria-disabled:bg-action-hover disabled:bg-surface-muted disabled:text-text-on-muted',
  outline:
    'border border-border-control bg-surface text-text hover:bg-surface-muted aria-disabled:bg-surface-muted',
};

interface ButtonProps extends Omit<ComponentProps<'button'>, 'className' | 'aria-disabled'> {
  /** Work is in progress: clicks are ignored, but the button keeps the keyboard focus. */
  busy?: boolean;
  variant?: keyof typeof variants;
  /** As wide as the form around it. */
  wide?: boolean;
}

/** Black is the main action of a page. Other variants of the design system are added with the first screen that needs them. */
export function Button({
  busy = false,
  variant = 'primary',
  wide = false,
  type = 'button',
  onClick,
  children,
  ...props
}: ButtonProps) {
  return (
    <button
      {...props}
      type={type}
      aria-disabled={busy}
      onClick={(event) => {
        if (busy) event.preventDefault();
        else onClick?.(event);
      }}
      className={`inline-flex min-h-touch cursor-pointer items-center justify-center gap-2 rounded-md px-4 py-2 font-medium transition-colors duration-(--duration-hover) disabled:cursor-not-allowed aria-disabled:cursor-progress ${variants[variant]} ${wide ? 'w-full' : ''}`}
    >
      {busy && <LoaderCircle aria-hidden size={20} strokeWidth={1.5} className="animate-spin" />}
      {children}
    </button>
  );
}
