import { defineConfig } from '@playwright/test';

export default defineConfig({
  testDir: './tests/relay-auth',
  timeout: 30_000,
  // The default 5 s assertion wait flaked under full-suite load on a cold Vite dev server
  // (owner-bootstrap 12-09, auth-recovery 12-10; both pass alone).
  expect: { timeout: 10_000 },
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
