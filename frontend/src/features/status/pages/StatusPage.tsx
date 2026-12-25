import { useQuery } from '@tanstack/react-query';
import type { ComponentProps } from 'react';
import { ApiError } from '../../../shared/api/client';
import { Button } from '../../../shared/ui/Button';
import { StatusMessage } from '../../../shared/ui/StatusMessage';
import { healthQuery } from '../api/health';

type Message = ComponentProps<typeof StatusMessage>;

const messages = {
  loading: {
    tone: 'loading',
    title: 'Đang kiểm tra backend…',
    children: 'Thường chỉ mất vài giây.',
  },
  up: {
    tone: 'success',
    title: 'Backend đang hoạt động',
    children: 'Frontend đã nhận được phản hồi từ backend.',
  },
  down: {
    tone: 'error',
    title: 'Backend chưa sẵn sàng',
    children: 'Backend có trả lời nhưng báo đang gặp sự cố. Nguyên nhân nằm trong log của backend.',
  },
  unreachable: {
    tone: 'error',
    title: 'Không kết nối được backend',
    children: 'Hãy kiểm tra kết nối mạng và backend đã chạy chưa, rồi thử lại.',
  },
  unexpected: {
    tone: 'error',
    title: 'Phản hồi không như mong đợi',
    children: 'Hãy thử lại. Nếu vẫn lỗi, dùng mã yêu cầu bên dưới để tìm trong log của backend.',
  },
} satisfies Record<string, Message>;

const timeFormat = new Intl.DateTimeFormat('vi-VN', { timeStyle: 'medium' });

/** Technical page: proves that browser, proxy, backend and design tokens work together. Not a shop screen. */
export function StatusPage() {
  const { data, error, isFetching, dataUpdatedAt, errorUpdatedAt, refetch } = useQuery(healthQuery);

  let message: Message = messages.loading;
  if (error) {
    const unreachable = error instanceof ApiError && error.kind === 'unreachable';
    message = unreachable ? messages.unreachable : messages.unexpected;
  } else if (data) {
    message = data.data === 'UP' ? messages.up : messages.down;
  }

  // After an error, "data" still holds the last good answer, so its request ID would be the wrong one.
  const requestId = error instanceof ApiError ? error.requestId : data?.requestId;
  const checkedAt = Math.max(dataUpdatedAt, errorUpdatedAt);

  return (
    <>
      <title>Trạng thái hệ thống · CUN</title>
      <h1 className="text-h1">Trạng thái hệ thống</h1>
      <p className="mt-2 text-text-muted">Trang kỹ thuật, không phải cửa hàng.</p>

      <section
        aria-label="Kết nối backend"
        className="mt-6 rounded-md border border-border bg-surface p-4 sm:p-6"
      >
        <StatusMessage {...message} />
        <dl className="mt-4 grid gap-1 text-body-sm text-text-muted">
          <div>
            <dt className="inline">Kiểm tra lúc: </dt>
            <dd className="inline tabular-nums">
              {checkedAt ? timeFormat.format(checkedAt) : '—'}
            </dd>
          </div>
          <div>
            <dt className="inline">Mã yêu cầu: </dt>
            <dd className="inline break-all">{requestId ?? '—'}</dd>
          </div>
        </dl>
        <div className="mt-6">
          <Button busy={isFetching} onClick={() => void refetch()}>
            {isFetching ? 'Đang kiểm tra…' : 'Kiểm tra lại'}
          </Button>
        </div>
      </section>
    </>
  );
}
