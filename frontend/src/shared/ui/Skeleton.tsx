/** Shape of a form while something is read. One text says it to screen readers. */
export function FormSkeleton() {
  return (
    <div role="status" className="grid gap-4">
      <span className="sr-only">Đang tải</span>
      <span aria-hidden className="h-8 w-16 rounded-sm bg-surface-muted" />
      <span aria-hidden className="h-touch rounded-sm bg-surface-muted" />
      <span aria-hidden className="h-touch rounded-sm bg-surface-muted" />
      <span aria-hidden className="h-touch rounded-md bg-surface-muted" />
    </div>
  );
}
