import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './tests/relay-auth',
  timeout: 30_000,
  reporter: [
    ['list'],
    ['junit', { outputFile: 'playwright-report/relay-auth-junit.xml' }],
  ],
  use: { browserName: 'chromium', channel: process.env.PLAYWRIGHT_CHANNEL, baseURL: 'http://127.0.0.1:4175' },
  webServer: {
    command: 'npm run dev -- --host 127.0.0.1 --port 4175 --strictPort',
    url: 'http://127.0.0.1:4175/tests/relay-auth/fixture.html',
    reuseExistingServer: false,
    timeout: 120_000,
  },
});
