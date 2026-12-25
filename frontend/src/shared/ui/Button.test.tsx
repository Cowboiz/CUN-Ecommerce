import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { expect, it, vi } from 'vitest';
import { Button } from './Button';

it('is a button with its text as name, and does not submit a form by accident', async () => {
  const submit = vi.fn((event: { preventDefault: () => void }) => {
    event.preventDefault();
  });
  const click = vi.fn();
  render(
    <form onSubmit={submit}>
      <Button onClick={click}>Lưu</Button>
    </form>,
  );

  await userEvent.click(screen.getByRole('button', { name: 'Lưu' }));

  expect(click).toHaveBeenCalledOnce();
  expect(submit).not.toHaveBeenCalled();
});

it.each(['{Enter}', ' '])('works with the key "%s"', async (key) => {
  const click = vi.fn();
  render(<Button onClick={click}>Lưu</Button>);

  await userEvent.tab();
  expect(screen.getByRole('button')).toHaveFocus();
  await userEvent.keyboard(key);

  expect(click).toHaveBeenCalledOnce();
});

it('does nothing when it is disabled', async () => {
  const click = vi.fn();
  render(
    <Button disabled onClick={click}>
      Lưu
    </Button>,
  );

  await userEvent.click(screen.getByRole('button'));

  expect(screen.getByRole('button')).toBeDisabled();
  expect(click).not.toHaveBeenCalled();
});

it('ignores clicks and submits while it is busy, but keeps the focus', async () => {
  const click = vi.fn();
  const submit = vi.fn();
  const form = (busy: boolean) => (
    <form onSubmit={submit}>
      <Button type="submit" busy={busy} onClick={click}>
        Lưu
      </Button>
    </form>
  );
  const { rerender } = render(form(false));
  await userEvent.tab();

  rerender(form(true));
  await userEvent.click(screen.getByRole('button'));
  await userEvent.keyboard('{Enter}');

  expect(screen.getByRole('button')).toHaveAttribute('aria-disabled', 'true');
  expect(screen.getByRole('button')).toHaveFocus();
  expect(click).not.toHaveBeenCalled();
  expect(submit).not.toHaveBeenCalled();
});
