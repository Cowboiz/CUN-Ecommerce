import { CircleAlert } from 'lucide-react';
import { errorText } from '../../../shared/lib/errorText';
import { Button } from '../../../shared/ui/Button';
import { EmptyState } from '../../../shared/ui/EmptyState';

export function NotLoaded({
  error,
  busy,
  onRetry,
}: {
  error: unknown;
  busy: boolean;
  onRetry: () => void;
}) {
  const { text, requestId } = errorText(error);
  return (
    <EmptyState Icon={CircleAlert} title="Không tải được địa chỉ" text={text} isError>
      <Button variant="outline" busy={busy} onClick={onRetry}>
        Thử lại
      </Button>
      {requestId && <p className="text-caption text-text-muted">Mã yêu cầu: {requestId}</p>}
    </EmptyState>
  );
}
