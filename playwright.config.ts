import { defineConfig, devices } from '@playwright/test';

// Ensure local preview health checks bypass corporate/local HTTP proxies
process.env.NO_PROXY = process.env.NO_PROXY ? `${process.env.NO_PROXY},127.0.0.1,localhost` : '127.0.0.1,localhost';
process.env.no_proxy = process.env.NO_PROXY;

export default defineConfig({
  testDir: './tests/e2e',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  reporter: 'html',
  use: {
    baseURL: 'http://127.0.0.1:4322',
    trace: 'on-first-retry'
  },
  projects: [
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] }
    }
  ],
  webServer: {
    command: 'node ./node_modules/astro/astro.js preview --port 4322 --host 127.0.0.1',
    url: 'http://127.0.0.1:4322/',
    reuseExistingServer: false,
    timeout: 60000
  }
});
