import { render, screen } from '@testing-library/react';
import { expect, it } from 'vitest';
import { StatusMessage } from './StatusMessage';

it.each(['loading', 'success', 'error'] as const)(
  'says "%s" with text, and hides the icon from screen readers',
  (tone) => {
    render(
      <StatusMessage tone={tone} title="Tiêu đề">
        Giải thích
      </StatusMessage>,
    );

    const status = screen.getByRole('status');
    expect(status).toHaveTextContent('Tiêu đềGiải thích');
    expect(status.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
  },
);

it('uses another icon for each tone, so colour is not the only difference', () => {
  const icons = (['loading', 'success', 'error'] as const).map((tone) => {
    const { container, unmount } = render(
      <StatusMessage tone={tone} title="Tiêu đề">
        Giải thích
      </StatusMessage>,
    );
    const drawing = container.querySelector('svg')?.innerHTML;
    unmount();
    return drawing;
  });

  expect(new Set(icons).size).toBe(3);
});

it('keeps its element when the state changes, so that screen readers announce it', () => {
  const { rerender } = render(
    <StatusMessage tone="loading" title="Đang tải">
      Chờ
    </StatusMessage>,
  );
  const before = screen.getByRole('status');

  rerender(
    <StatusMessage tone="error" title="Lỗi">
      Thử lại
    </StatusMessage>,
  );

  expect(screen.getByRole('status')).toBe(before);
  expect(before).toHaveTextContent('Lỗi');
});
