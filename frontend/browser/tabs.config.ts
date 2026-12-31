import { defineConfig } from '@playwright/test';
import { options } from './options';

/** Needs only the built files: the backend is a model (test/fakeBackend.ts), so that a test can stop it at any point. */
export default defineConfig({
  ...options,
  testMatch: ['tabs.spec.ts', 'pages.spec.ts', 'accounts.spec.ts'],
  fullyParallel: true,
  workers: 2,
  outputDir: '../node_modules/.cache/browser',
});
