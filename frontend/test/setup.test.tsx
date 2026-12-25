import { render } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';
import { backendAnswers, server, up } from './server';

// The two tests belong together: the second one must not see anything of the first one.
describe('the state of a test', () => {
  it('is left behind on purpose', () => {
    backendAnswers(() => up());
    vi.stubGlobal('leftover', true);
    render(<p>leftover</p>);

    expect(server.listHandlers()).toHaveLength(1);
  });

  it('is gone in the next test', () => {
    expect(server.listHandlers()).toHaveLength(0);
    expect(globalThis).not.toHaveProperty('leftover');
    expect(document.body).toBeEmptyDOMElement();
  });
});
