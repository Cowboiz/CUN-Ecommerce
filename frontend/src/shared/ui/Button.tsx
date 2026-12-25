import type { ComponentProps } from 'react';

interface ButtonProps extends Omit<ComponentProps<'button'>, 'className' | 'aria-disabled'> {
  /** Work is in progress: clicks are ignored, but the button keeps the keyboard focus. */
  busy?: boolean;
}

/** Standard primary button. Other variants of the design system are added with the first screen that needs them. */
export function Button({ busy = false, type = 'button', onClick, ...props }: ButtonProps) {
  return (
    <button
      {...props}
      type={type}
      aria-disabled={busy}
      onClick={(event) => {
        if (busy) event.preventDefault();
        else onClick?.(event);
      }}
      className="inline-flex min-h-touch cursor-pointer items-center justify-center rounded-md bg-action px-4 py-2 font-medium text-text-inverse transition-colors duration-(--duration-hover) hover:bg-action-hover disabled:cursor-not-allowed disabled:bg-surface-muted disabled:text-text-on-muted aria-disabled:cursor-progress aria-disabled:bg-action-hover"
    />
  );
}
