import { defineConfig } from '@playwright/test';

/** Seeds an environment whose servers are already running: the extension test by default, or the file named in `E2E_SEMILLA`. */
export default defineConfig({
  testDir: './e2e/manual',
  testMatch: process.env.E2E_SEMILLA ?? 'extension.seed.ts',
  workers: 1,
  timeout: 240_000,
  reporter: [['dot']],
  outputDir: 'test-results',
  use: { baseURL: 'http://127.0.0.1:5173', trace: 'off', screenshot: 'off', video: 'off' },
});
