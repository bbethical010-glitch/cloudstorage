import { applyD1Migrations, env } from 'cloudflare:test';

await applyD1Migrations(env.CONTROL_DB, env.TEST_MIGRATIONS);

import { beforeEach } from 'vitest';

const TABLES = [
  'admin_credentials', 'admin_sessions', 'auth_challenges', 'admin_meta', 'rate_limits', 'admin_audit',
  'relay_samples', 'nodes', 'request_nonces', 'node_events', 'config', 'blocklist', 'abuse_reports',
  'credential_meta', 'cache', 'push_tokens', 'push_log', 'notification_campaigns', 'notification_deliveries', 'notification_templates',
  'service_errors', 'problem_reports', 'signups',
];

beforeEach(async () => {
  await env.CONTROL_DB.batch(TABLES.map((t) => env.CONTROL_DB.prepare(`DELETE FROM ${t}`)));
});
