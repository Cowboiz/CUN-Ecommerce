import { useRef, useState } from 'react';
import type { FieldValues, Path, UseFormReturn } from 'react-hook-form';
import { ApiError } from '../../../shared/api/client';

/**
 * Connects a field: checked when it is left with a value, then while typing for as long as it is wrong, and at the submit.
 * An empty field is not wrong before that.
 */
export function field<T extends FieldValues>(form: UseFormReturn<T>, name: Path<T>) {
  return {
    ...form.register(name, {
      onBlur: () => {
        if (form.getValues(name) !== '') void form.trigger(name);
      },
      onChange: () => {
        if (form.getFieldState(name).error) void form.trigger(name);
      },
    }),
    error: form.getFieldState(name, form.formState).error?.message,
  };
}

/** Shows fields that the server refused, with our own words. False if it named none that this form knows. */
export function showFieldErrors<T extends FieldValues>(
  form: UseFormReturn<T>,
  error: unknown,
  texts: Partial<Record<Path<T>, string>>,
): boolean {
  if (!(error instanceof ApiError) || error.code !== 'VALIDATION_FAILED') return false;
  const known = (Object.entries(texts) as [Path<T>, string][]).filter(([name]) =>
    error.fields?.includes(name),
  );
  known.forEach(([name, message], index) => {
    form.setError(name, { type: 'server', message }, { shouldFocus: index === 0 });
  });
  return known.length > 0;
}

export interface Failure {
  error: unknown;
  /** The same failure again is a new one, which must be announced again. */
  number: number;
}

/** Runs one action at a time and keeps its failure. A second click before the first render is ignored too. */
export function useAction() {
  const running = useRef(false);
  const count = useRef(0);
  const [failure, setFailure] = useState<Failure>();

  /** `handled` says whether the page itself has shown the error, for example at a field. */
  async function run(work: () => Promise<void>, handled?: (error: unknown) => boolean) {
    if (running.current) return;
    running.current = true;
    setFailure(undefined);
    try {
      await work();
    } catch (error) {
      if (!handled?.(error)) setFailure({ error, number: ++count.current });
    } finally {
      running.current = false;
    }
  }

  return { run, failure };
}
