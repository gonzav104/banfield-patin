import { defineConfig } from '@playwright/test';

/** Seeds the manual test environment (tools/entorno-prueba). Not part of the E2E suite: the servers are already running. */
export default defineConfig({
  testDir: './e2e/manual',
  testMatch: '*.seed.ts',
  workers: 1,
  timeout: 240_000,
  reporter: [['dot']],
  outputDir: 'test-results',
  use: { baseURL: 'http://127.0.0.1:5173', trace: 'off', screenshot: 'off', video: 'off' },
});
