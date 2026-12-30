import type { PlaywrightTestConfig } from '@playwright/test';

/**
 * A browser that is already installed; none is downloaded. Edge belongs to Windows, and GitHub's computers have Chrome. Another
 * one: set CUN_BROWSER to a channel of Playwright. Without it on the computer every test fails and names it.
 */
const channel = process.env.CUN_BROWSER ?? (process.platform === 'win32' ? 'msedge' : 'chrome');

export const options = {
  forbidOnly: Boolean(process.env.CI),
  // A test that only sometimes works is a fault.
  retries: 0,
  timeout: 30_000,
  reporter: 'list',
  use: {
    channel,
    locale: 'vi-VN',
    // No recordings: they would contain passwords and tokens.
    trace: 'off',
    video: 'off',
    screenshot: 'off',
  },
} satisfies PlaywrightTestConfig;
