import { defineConfig } from '@playwright/test';
import { options } from './options';

/** Against the complete system. scripts/test-stack.ps1 starts it and sets CUN_URL and CUN_MAIL_URL. */
if (!process.env.CUN_URL) throw new Error('CUN_URL is missing. scripts/test-stack.ps1 sets it.');

export default defineConfig({
  ...options,
  testMatch: ['system.spec.ts', 'accounts.spec.ts'],
  // nginx and the backend count requests for each address of a computer.
  workers: 1,
  outputDir: '../node_modules/.cache/browser-system',
});
