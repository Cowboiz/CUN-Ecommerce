import { defineConfig } from '@hey-api/openapi-ts';

// Only types. The client in src/shared/api/client.ts still checks every answer while the application runs.
export default defineConfig({
  input: '../docs/openapi.json',
  output: { path: 'src/shared/api/generated', entryFile: false },
  plugins: ['@hey-api/typescript'],
});
