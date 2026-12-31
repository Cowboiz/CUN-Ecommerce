import { type ReactNode, useEffect, useId, useRef } from 'react';
import { Button } from './Button';

interface ConfirmDialogProps {
  title: string;
  children: ReactNode;
  keep: string;
  confirm: string;
  confirming: string;
  busy: boolean;
  onConfirm: () => void;
  onClose: () => void;
}

/**
 * Asks before something that cannot be undone. The native element keeps the focus inside, closes with Escape and gives the focus
 * back to the button that opened it. Show it by rendering it.
 */
export function ConfirmDialog({
  title,
  children,
  keep,
  confirm,
  confirming,
  busy,
  onConfirm,
  onClose,
}: ConfirmDialogProps) {
  const id = useId();
  const dialog = useRef<HTMLDialogElement>(null);
  const safe = useRef<HTMLButtonElement>(null);

  useEffect(() => {
    const element = dialog.current;
    element?.showModal();
    // The harmless answer, so that Enter alone never deletes anything.
    safe.current?.focus();
    return () => {
      element?.close();
    };
  }, []);

  return (
    <dialog
      ref={dialog}
      aria-labelledby={`${id}-title`}
      aria-describedby={`${id}-text`}
      onCancel={(event) => {
        // The request is on its way, and closing would look as if it had been stopped.
        if (busy) event.preventDefault();
      }}
      onClose={() => {
        // The event comes later. React in development closes and opens again at once, which is no answer.
        if (dialog.current && !dialog.current.open) onClose();
      }}
      className="m-auto w-full max-w-form bg-transparent p-4 text-text backdrop:bg-overlay"
    >
      <div className="grid gap-4 rounded-lg bg-surface p-6 shadow-dialog">
        <h2 id={`${id}-title`} className="text-h2">
          {title}
        </h2>
        <div id={`${id}-text`} className="grid gap-2 wrap-anywhere">
          {children}
        </div>
        <div className="flex flex-wrap justify-end gap-3">
          <Button ref={safe} variant="outline" busy={busy} onClick={onClose}>
            {keep}
          </Button>
          <Button variant="destructive" busy={busy} onClick={onConfirm}>
            {busy ? confirming : confirm}
          </Button>
        </div>
      </div>
    </dialog>
  );
}
