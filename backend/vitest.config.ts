import { cloudflareTest, readD1Migrations } from '@cloudflare/vitest-plugin';
import { defineConfig } from 'vitest/config';
import { generateKeyPairSync } from 'node:crypto';

// Throwaway service account so FCM code paths run; tests never let it reach Google.
const testKey = generateKeyPairSync('rsa', { modulusLength: 2048, privateKeyEncoding: { type: 'pkcs8', format: 'pem' }, publicKeyEncoding: { type: 'spki', format: 'pem' } });
const TEST_SERVICE_ACCOUNT = JSON.stringify({
  type: 'service_account',
  project_id: 'esc-test-project',
  client_email: 'fcm@esc-test-project.iam.gserviceaccount.com',
  private_key: testKey.privateKey,
  token_uri: 'https://oauth2.googleapis.com/token',
});

export default defineConfig(async () => {
  const migrations = await readD1Migrations('./migrations');
  return {
    plugins: [
      cloudflareTest({
        main: './src/admin/index.ts',
        wrangler: { configPath: './wrangler.admin.jsonc' },
        miniflare: {
          // Only the downloads Worker has it (wrangler.downloads.jsonc).
          r2Buckets: ['INSTALLERS'],
          bindings: {
            TEST_MIGRATIONS: migrations,
            IP_HASH_SALT: 'test-salt',
            ADMIN_SETUP_TOKEN: 'test-setup-token-0123456789abcdef',
            RELAY_HMAC_SECRET: 'test-relay-secret-0123456789abcdef0123',
            RP_ID: 'localhost',
            RP_ORIGIN: 'http://localhost:8787',
            API_BASE_URL: '',
            // The deployed Worker sits behind Cloudflare Access; the tests must not need a local .dev.vars to switch it off.
            ACCESS_REQUIRED: 'false',
            ACCESS_TEAM_DOMAIN: '',
            ACCESS_AUD: '',
            FCM_SERVICE_ACCOUNT: TEST_SERVICE_ACCOUNT,
            PLAY_PACKAGE_NAME: 'com.example.app',
          },
        },
      }),
    ],
    test: { setupFiles: ['./test/apply-migrations.ts'], include: ['test/**/*.test.ts'] },
  };
});
