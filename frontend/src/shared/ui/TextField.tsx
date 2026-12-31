import { CircleAlert } from 'lucide-react';
import { type ComponentProps, type ReactNode, useId, useState } from 'react';

interface FieldProps extends Omit<ComponentProps<'input'>, 'id' | 'className' | 'placeholder'> {
  label: string;
  hint?: string;
  error?: string | undefined;
  /** Belongs to the error, for example a link that solves it. */
  errorAction?: ReactNode;
}

const box =
  'min-h-touch w-full rounded-sm border border-border-control bg-surface px-3 py-2 read-only:border-border read-only:bg-surface-muted read-only:text-text-on-muted aria-invalid:border-error-text aria-invalid:outline-1 aria-invalid:-outline-offset-2 aria-invalid:outline-error-text focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-focus';

/** Label, hint, input and error as one unit, connected for screen readers. */
export function TextField(props: FieldProps) {
  return <Field {...props} />;
}

/** With a button that shows the password. This replaces a second field for repeating it. */
export function PasswordField(props: Omit<FieldProps, 'type'>) {
  const [visible, setVisible] = useState(false);
  return (
    <Field
      {...props}
      type={visible ? 'text' : 'password'}
      // Not the business of these helpers while the password is visible.
      autoCapitalize="none"
      autoCorrect="off"
      spellCheck={false}
      after={
        <button
          type="button"
          // Begins with the visible word, so that it also works by voice.
          aria-label={visible ? 'Ẩn mật khẩu' : 'Hiện mật khẩu'}
          onClick={() => {
            setVisible(!visible);
          }}
          className="absolute inset-y-0 right-0 min-w-touch cursor-pointer rounded-sm px-3 font-medium underline underline-offset-4"
        >
          {visible ? 'Ẩn' : 'Hiện'}
        </button>
      }
    />
  );
}

function Field({
  label,
  hint,
  error,
  errorAction,
  after,
  ...input
}: FieldProps & { after?: ReactNode }) {
  const id = useId();
  const described = [hint && `${id}-hint`, error && `${id}-error`].filter(Boolean).join(' ');
  return (
    <div className="grid gap-1">
      <label htmlFor={id} className="justify-self-start font-medium">
        {label}
      </label>
      {hint && (
        <p id={`${id}-hint`} className="text-body-sm text-text-muted">
          {hint}
        </p>
      )}
      <div className="relative">
        <input
          {...input}
          id={id}
          aria-invalid={error !== undefined}
          aria-describedby={described || undefined}
          className={`${box} ${after ? 'pr-16' : ''}`}
        />
        {after}
      </div>
      {error && (
        <p className="flex items-start gap-1 text-body-sm text-error-text">
          <CircleAlert aria-hidden size={20} strokeWidth={1.5} className="shrink-0" />
          <span>
            <span id={`${id}-error`}>{error}</span> {errorAction}
          </span>
        </p>
      )}
    </div>
  );
}
