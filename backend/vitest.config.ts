import { cloudflareTest, readD1Migrations } from '@cloudflare/vitest-plugin';
import { defineConfig } from 'vitest/config';

export default defineConfig(async () => {
  const migrations = await readD1Migrations('./migrations');
  return {
    plugins: [
      cloudflareTest({
        main: './src/admin/index.ts',
        wrangler: { configPath: './wrangler.admin.jsonc' },
        miniflare: {
          bindings: {
            TEST_MIGRATIONS: migrations,
            IP_HASH_SALT: 'test-salt',
            ADMIN_SETUP_TOKEN: 'test-setup-token-0123456789abcdef',
            RELAY_HMAC_SECRET: 'test-relay-secret-0123456789abcdef0123',
            RP_ID: 'localhost',
            RP_ORIGIN: 'http://localhost:8787',
            API_BASE_URL: '',
          },
        },
      }),
    ],
    test: { setupFiles: ['./test/apply-migrations.ts'], include: ['test/**/*.test.ts'] },
  };
});
