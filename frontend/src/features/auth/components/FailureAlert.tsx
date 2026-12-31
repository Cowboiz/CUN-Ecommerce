import type { ReactNode } from 'react';
import { Alert } from '../../../shared/ui/Alert';
import { errorText } from '../lib/errorText';
import type { Failure } from '../lib/form';

interface FailureAlertProps {
  failure: Failure | undefined;
  /** Replaces the usual explanation. */
  text?: string | undefined;
  keepFocus?: boolean;
  children?: ReactNode;
}

export function FailureAlert({ failure, text, keepFocus, children }: FailureAlertProps) {
  if (!failure) return null;
  const known = errorText(failure.error);
  return (
    <Alert
      key={failure.number}
      tone={known.tone}
      title={known.title}
      {...(keepFocus === undefined ? {} : { keepFocus })}
    >
      <p>
        {text ?? known.text} {children}
      </p>
      {known.requestId && (
        <p className="mt-1 text-caption text-text-on-muted">Mã yêu cầu: {known.requestId}</p>
      )}
    </Alert>
  );
}
