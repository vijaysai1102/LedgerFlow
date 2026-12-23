import { defineConfig } from '@playwright/test';

/** Runs against the composed stack with demo data. Uses the installed Chrome, so no browser download is needed. */
export default defineConfig({
  testDir: './e2e',
  timeout: 90_000,
  // The first requests after a start are slow while the JVM warms up, above all on a busy laptop.
  expect: { timeout: 15_000 },
  workers: 1,
  reporter: 'list',
  use: { baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000', channel: 'chrome', viewport: { width: 1360, height: 900 }, trace: 'retain-on-failure' },
});
