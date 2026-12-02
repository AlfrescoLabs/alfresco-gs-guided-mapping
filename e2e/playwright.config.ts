import { defineConfig } from '@playwright/test';

/**
 * E2E_BASE_URL points the tests at a tool that is already running (for example the UI dev server);
 * then the global setup does not start the Compose stack. E2E_REPOSITORY_URL is the Alfresco base URL as
 * the tool sees it (inside Compose: http://alfresco:8080).
 */
const external = !!process.env.E2E_BASE_URL;

export default defineConfig({
  testDir: 'tests',
  timeout: 180_000,
  expect: { timeout: 30_000 },
  fullyParallel: false,
  workers: 1,
  reporter: [['list']],
  globalSetup: external ? undefined : './global-setup.ts',
  globalTeardown: external || process.env.E2E_KEEP_STACK ? undefined : './global-teardown.ts',
  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://127.0.0.1:8090',
    channel: process.env.E2E_BROWSER_CHANNEL ?? 'chrome',
    viewport: { width: 1440, height: 1000 },
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
  },
});
