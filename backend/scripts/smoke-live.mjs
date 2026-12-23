#!/usr/bin/env node
// A quick look at the live services after a deploy. It only reads, signs in nowhere and sends nothing about anyone.
//   npm --prefix backend run smoke:live
// Exit code 1 if anything is wrong; docs/production/OPERATIONS.md says how to go back to the last good version.
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const config = readFileSync(join(dirname(fileURLToPath(import.meta.url)), '../wrangler.admin.jsonc'), 'utf8');
const setting = (name) => new RegExp(`"${name}":\\s*"([^"]*)"`).exec(config)?.[1] ?? '';
const RELAY = process.env.RELAY_BASE_URL ?? setting('RELAY_BASE_URL');
const API = process.env.API_BASE_URL ?? setting('API_BASE_URL');
const ADMIN = process.env.ADMIN_BASE_URL ?? setting('RP_ORIGIN');

/** A sleeping relay takes up to a minute, and a lost connection is tried again: neither is a bad deploy. */
async function ask(url, init = {}) {
  for (let attempt = 1; ; attempt++) {
    try {
      return await fetch(url, { redirect: 'manual', ...init, signal: AbortSignal.timeout(70_000) });
    } catch (error) {
      if (attempt === 4) throw new Error(`no answer (${error.cause?.code ?? error.name})`);
    }
  }
}
const expect = (ok, message) => {
  if (!ok) throw new Error(message);
};

const checks = {
  'relay is ready': async () => {
    const res = await ask(`${RELAY}/health/ready`);
    expect(res.status === 200, `HTTP ${res.status}`);
  },
  'web console loads, with its script and style': async () => {
    const page = await ask(`${RELAY}/`);
    const html = await page.text();
    const files = [...html.matchAll(/(?:src|href)="\.?\/?(assets\/[^"]+)"/g)].map((m) => m[1]);
    expect(page.status === 200 && files.length >= 2, `HTTP ${page.status}, ${files.length} files named`);
    for (const file of files) expect((await ask(`${RELAY}/${file}`)).status === 200, `${file} is missing`);
  },
  'web console protections are on': async () => {
    const { headers } = await ask(`${RELAY}/`);
    for (const name of ['content-security-policy', 'x-content-type-options', 'strict-transport-security']) expect(headers.get(name), `no ${name}`);
  },
  'files need a sign-in': async () => {
    const res = await ask(`${RELAY}/api/nodes`, { headers: { 'X-Node-Id': '0'.repeat(64) } });
    expect(res.status === 401, `HTTP ${res.status} instead of 401`);
  },
  'control API answers': async () => {
    const body = await (await ask(`${API}/v1/health`)).json();
    expect(body.ok && body.relayIngestConfigured && body.ipSaltConfigured, JSON.stringify(body));
  },
  'scheduled jobs are running': async () => {
    const res = await ask(`${API}/v1/health/jobs`);
    expect(res.status === 200, `HTTP ${res.status}`);
  },
  'app settings are served': async () => {
    const body = await (await ask(`${API}/v1/public/config`)).json();
    expect(Number.isInteger(body.min_app_version_code) && typeof body.remote_access_enabled === 'boolean', 'settings are missing');
    expect(['macos', 'windows'].every((system) => typeof body[`desktop_latest_${system}`] === 'string' && typeof body[`desktop_min_${system}`] === 'string'), 'the versions for computers are missing');
  },
  'control API refuses unsigned requests': async () => {
    const res = await ask(`${API}/v1/node/checkin`, { method: 'POST', body: '{}' });
    expect(res.status === 401, `HTTP ${res.status} instead of 401`);
  },
  'dashboard is closed to strangers': async () => {
    const res = await ask(`${ADMIN}/api/overview`);
    // Cloudflare Access sends a stranger to its sign-in page before the Worker is even asked.
    expect([302, 401, 403].includes(res.status), `HTTP ${res.status}`);
  },
};

const results = await Promise.all(
  Object.entries(checks).map(([name, check]) => check().then(() => [name, null], (error) => [name, error.message])),
);
for (const [name, problem] of results) console.log(problem ? `FAIL  ${name}: ${problem}` : `ok    ${name}`);
const failed = results.filter(([, problem]) => problem).length;
console.log(failed ? `${failed} of ${results.length} checks failed.` : `All ${results.length} checks passed.`);
process.exit(failed ? 1 : 0);
