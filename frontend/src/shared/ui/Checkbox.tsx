import { type ComponentProps, useId } from 'react';

interface CheckboxProps extends Omit<ComponentProps<'input'>, 'id' | 'type' | 'className'> {
  label: string;
  hint?: string | undefined;
}

/** The label belongs to the target, which is therefore as high as a button. */
export function Checkbox({ label, hint, ...input }: CheckboxProps) {
  const id = useId();
  return (
    <div>
      <label className="flex min-h-touch cursor-pointer items-center gap-3 has-disabled:cursor-not-allowed">
        <input
          {...input}
          type="checkbox"
          aria-describedby={hint ? `${id}-hint` : undefined}
          className="size-6 shrink-0 accent-action"
        />
        {label}
      </label>
      {hint && (
        <p id={`${id}-hint`} className="text-body-sm text-text-muted">
          {hint}
        </p>
      )}
    </div>
  );
}
