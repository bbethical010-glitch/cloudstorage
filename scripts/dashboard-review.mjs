#!/usr/bin/env node
// Admin dashboard review (G7): serves the built dashboard (backend/dashboard/dist), answers its admin API with
// fixture data, screenshots every page in light and dark, and measures text contrast (WCAG AA) on each page.
// The real dashboard sits behind Cloudflare Access and passkeys; this never talks to the live Worker.
//   npm --prefix backend run build:dashboard && node scripts/dashboard-review.mjs [screenshot-dir]
// Exit code 1 if any text fails contrast. PLAYWRIGHT_CHANNEL=chrome uses the installed Chrome.
import { createServer } from 'node:http';
import { readFileSync, existsSync, mkdirSync, statSync } from 'node:fs';
import { dirname, extname, join } from 'node:path';
import { createRequire } from 'node:module';
import { fileURLToPath } from 'node:url';

const root = join(dirname(fileURLToPath(import.meta.url)), '..');
const dist = join(root, 'backend/dashboard/dist');
if (!existsSync(join(dist, 'index.html'))) { console.error('Build first: npm --prefix backend run build:dashboard'); process.exit(2); }
const shots = process.argv[2];
if (shots) mkdirSync(shots, { recursive: true });

const types = { '.html': 'text/html', '.js': 'text/javascript', '.css': 'text/css', '.svg': 'image/svg+xml', '.woff2': 'font/woff2' };
const server = createServer((req, res) => {
  const path = decodeURIComponent(new URL(req.url, 'http://x').pathname);
  let file = join(dist, path);
  if (!file.startsWith(dist) || !existsSync(file) || statSync(file).isDirectory()) file = join(dist, 'index.html');
  res.writeHead(200, { 'content-type': types[extname(file)] || 'application/octet-stream' });
  res.end(readFileSync(file));
}).listen(0);
const base = `http://127.0.0.1:${server.address().port}`;

// ---- Fixture data (shapes from backend/dashboard/src) ----
const now = Date.now();
const H = 3_600_000, D = 24 * H;
const stats = (n) => ({ samples: 288 * n, uptime: 0.996, latencyP50: 142, latencyP95: 610, coldStarts: 2 * n, restarts: n, failures: 3 * n,
  requests: 18_400 * n, streamedBytes: 4.2e9 * n, rejections: 12 * n, timeouts: 4 * n });
const overview = {
  generatedAt: now,
  relay: { status: 'degraded', latest: { at: now - 4 * 60_000, ok: true, httpStatus: 200, latencyMs: 188, coldStart: false, ready: true,
    degradedReasons: ['turn_unconfigured'], connectedNodes: 14, connectedBrowsers: 9, pendingRequests: 2, activeStreams: 3, error: null, trigger: 'cron' },
    probeIntervalMinutes: 5, lastCronProbeAt: now - 4 * 60_000, day: stats(1), week: stats(7) },
  fleet: { total: 61, active24h: 23, active7d: 47, onlineNow: 14, computers: 12, belowMinVersion: 3, minVersion: 118, wired: true },
  push: { configured: true, tokens: 52, sent24h: 37, failed24h: 2 },
  security: { activeSessions: 2, failedLogins24h: 1, openAbuseReports: 2, openProblems: 3, activeBlocks: 4, accessEnforced: true },
  config: { remoteAccessEnabled: true, maintenanceBanner: '' },
  controlApi: { reachable: true, error: null, configured: true },
  turn: { configured: false, sampledAt: now - 4 * 60_000 },
  traffic: { direct: 412e9, turn: 31e9, relay: 57e9, devices: 9 },
  attention: [
    { severity: 'critical', title: '2 abuse reports are open', detail: 'Review them before they age past 24 hours.', href: '/abuse' },
    { severity: 'warning', title: 'TURN is not configured on the relay', detail: 'Direct connections behind strict NAT will fall back to the relay.', href: '/relay' },
    { severity: 'info', title: '3 phones are below the minimum version', detail: 'They will be asked to update on next check-in.', href: '/fleet' },
  ],
};
const relaySeries = (range) => {
  const bucketMs = range === '7d' ? 6 * H : H; const n = range === '7d' ? 28 : 24;
  return { range, bucketMs, stats: stats(range === '7d' ? 7 : 1), relayBaseUrl: 'https://easy-storage-relay.onrender.com',
    points: Array.from({ length: n * 2 }, (_, i) => ({ at: now - (n * 2 - i) * bucketMs / 2, ok: i !== 17, latencyMs: 120 + Math.round(90 * Math.abs(Math.sin(i / 3))) + (i === 30 ? 900 : 0),
      coldStart: i < 18 || i === 30, connectedNodes: 8 + (i % 7), connectedBrowsers: 4 + (i % 5), activeStreams: i % 4 })),
    buckets: Array.from({ length: n }, (_, i) => ({ at: now - (n - i) * bucketMs, requests: 500 + Math.round(400 * Math.abs(Math.sin(i / 2))), streamedBytes: 1e8 + i * 3e7,
      rejections: i % 6 === 0 ? 3 : 0, timeouts: i % 9 === 0 ? 1 : 0, probes: 12, failures: i === 8 ? 1 : 0 })),
    events: [{ at: now - 15 * H, kind: 'cold_start', detail: 'First probe after idle took 21.4 s' }, { at: now - 9 * H, kind: 'down', detail: 'HTTP 502 from Render for 1 probe' },
      { at: now - 2 * H, kind: 'degraded', detail: 'turn_unconfigured' }] };
};
const node = (i, extra = {}) => ({ node_id: `n_${(0x5a3f00 + i * 7919).toString(16)}`, first_seen_at: now - (40 - i) * D, last_seen_at: now - i * 37 * 60_000,
  app_version_name: i % 5 === 0 ? '1.17' : '1.18', app_version_code: i % 5 === 0 ? 117 : 118, android_sdk: [34, 35, 33, 36][i % 4],
  manufacturer: ['OnePlus', 'vivo', 'Samsung', 'Google'][i % 4], model: ['CPH2449', 'V2309', 'SM-S921B', 'Pixel 8'][i % 4],
  notifications_enabled: i % 6 === 0 ? 0 : 1, relay_online: i % 3 === 0 ? 0 : 1, relay_state_at: now - i * 20 * 60_000, push_enabled: i % 6 === 0 ? 0 : 1, platform: 'android', os_name: null, os_version: null, ...extra });
const fleet = { kind: 'phones', counts: { phones: 49, computers: 12 }, nodes: Array.from({ length: 9 }, (_, i) => node(i)),
  distributions: { appVersion: [{ label: '1.18', n: 49 }, { label: '1.17', n: 9 }, { label: '1.16', n: 3 }], system: [{ label: '35', n: 22 }, { label: '34', n: 19 }, { label: '36', n: 12 }, { label: '33', n: 8 }],
    manufacturer: [{ label: 'Samsung', n: 21 }, { label: 'OnePlus', n: 14 }, { label: 'vivo', n: 13 }, { label: 'Google', n: 9 }, { label: 'Other', n: 4 }] },
  dailyActive: Array.from({ length: 30 }, (_, i) => ({ day: now - (30 - i) * D, n: 14 + Math.round(9 * Math.abs(Math.sin(i / 4))) })), alertNode: node(1).node_id };
const computers = { ...fleet, kind: 'computers', alertNode: '', nodes: Array.from({ length: 6 }, (_, i) => node(20 + i, { app_version_name: i % 3 ? '1.0.1' : '1.0.0', app_version_code: null, android_sdk: null, manufacturer: null, model: null, push_enabled: 0, notifications_enabled: 0,
    platform: i % 2 ? 'windows' : 'macos', os_name: i % 2 ? 'Windows 11' : 'macOS', os_version: i % 2 ? '10.0' : '15.2' })),
  distributions: { appVersion: [{ label: '1.0.1', n: 8 }, { label: '1.0.0', n: 4 }], system: [{ label: 'Windows 11', n: 6 }, { label: 'macOS 15.2', n: 4 }, { label: 'Windows 10', n: 2 }], manufacturer: [] } };
const cached = (data, ago = 6 * 60_000) => ({ data, fetchedAt: now - ago, error: null, configured: true });
const iso = (ms) => new Date(ms).toISOString();
const project = { repo: 'bbethical010-glitch/cloudstorage',
  github: cached({ defaultBranch: 'main',
    workflows: [{ name: 'Android CI', status: 'completed', conclusion: 'success', branch: 'main', event: 'push', title: 'Graphite Signal redesign G5–G6', sha: '79356218', createdAt: iso(now - 3 * H), url: 'https://github.com' },
      { name: 'Android instrumentation', status: 'in_progress', conclusion: null, branch: 'main', event: 'push', title: 'Graphite Signal redesign G5–G6', sha: '79356218', createdAt: iso(now - 3 * H), url: 'https://github.com' },
      { name: 'Container smoke', status: 'completed', conclusion: 'failure', branch: 'redesign/dashboard', event: 'pull_request', title: 'Dashboard redesign', sha: 'a1b2c3d4', createdAt: iso(now - H), url: 'https://github.com' }],
    recentRuns: Array.from({ length: 6 }, (_, i) => ({ name: ['Android CI', 'Container smoke', 'Android instrumentation'][i % 3], conclusion: i === 2 ? 'failure' : 'success', status: 'completed', branch: 'main', createdAt: iso(now - i * 5 * H), durationSec: 300 + i * 70 })),
    pulls: [{ number: 24, title: 'Graphite Signal for the admin dashboard', author: 'bbethical010-glitch', draft: false, createdAt: iso(now - H), url: 'https://github.com' }],
    releases: [{ name: 'Enablit 1.18', tag: 'v1.18', publishedAt: iso(now - 9 * D), prerelease: false, url: 'https://github.com' }],
    commits: Array.from({ length: 4 }, (_, i) => ({ sha: (0xabc1230 + i).toString(16), message: ['Merge pull request #23', 'feat(redesign): G6 verification', 'feat(redesign): G5 weather icon', 'docs(progress): record deploy'][i], author: 'Codex', date: iso(now - i * 4 * H), url: 'https://github.com' })) }),
  render: cached({ service: { name: 'easy-storage-relay', suspended: 'not_suspended', plan: 'free', region: 'oregon', url: 'https://easy-storage-relay.onrender.com', updatedAt: iso(now - 3 * H) },
    deploys: [{ id: 'dep-1', status: 'live', trigger: 'new_commit', commit: '79356218', message: 'Merge pull request #23', createdAt: iso(now - 3 * H), finishedAt: iso(now - 3 * H + 6 * 60_000) },
      { id: 'dep-0', status: 'deactivated', trigger: 'new_commit', commit: '11196d8f', message: 'Merge pull request #22', createdAt: iso(now - 30 * H), finishedAt: iso(now - 30 * H + 5 * 60_000) }] }) };
const campaign = (i, status) => ({ id: `c${i}`, createdAt: now - i * 26 * H, createdBy: 'MacBook passkey', title: ['Scheduled maintenance tonight', 'Update to 1.18', 'Your cloud went offline'][i % 3],
  body: 'The online service restarts at 02:00 UTC for about five minutes.', channel: i % 2 ? 'cloud_status' : 'announcements', priority: i === 0 ? 'high' : 'normal',
  audienceLabel: i === 1 ? 'App version below 118' : 'All phones', status, scheduledFor: status === 'scheduled' ? now + 5 * H : null, startedAt: now - i * 26 * H, finishedAt: status === 'sent' ? now - i * 26 * H + 60_000 : null,
  total: 52, sent: status === 'sent' ? 50 : 0, failed: status === 'sent' ? 2 : 0, removed: 1, pending: status === 'scheduled' ? 52 : 0 });
const notifications = { fcmConfigured: true, fcmProblem: null, fcmProject: 'enablit-push', reachablePhones: 52, sentLast7Days: 137, limits: { title: 65, body: 240, batch: 500 },
  campaigns: [campaign(0, 'scheduled'), campaign(1, 'sent'), campaign(2, 'sent'), campaign(3, 'cancelled')] };
const auth = (signedIn) => ({ enrolled: true, devicePasskeys: 2, setupAvailable: false, setupBlockedReason: null, rpId: 'easy-storage-control-admin.example.workers.dev',
  accessEnforced: true, accessEmail: 'owner@example.com',
  session: signedIn ? { passkeyName: 'MacBook passkey', createdAt: now - 20 * 60_000, expiresAt: now + 11 * H, idleExpiresAt: now + 27 * 60_000, stepUpValidUntil: null } : null });
const responses = {
  '/overview': overview, '/fleet': fleet, '/project': project, '/notifications': notifications,
  '/notification-templates': { templates: [{ id: 't1', name: 'Maintenance', title: 'Scheduled maintenance', body: 'The online service restarts briefly tonight.', channel: 'announcements' }] },
  '/notifications/recipients': { phones: fleet.nodes.slice(0, 5).map(({ node_id, app_version_name, android_sdk, manufacturer, model, last_seen_at }) => ({ node_id, app_version_name, android_sdk, manufacturer, model, last_seen_at })) },
  '/config': { items: [
    ...[['latest_macos', 'Newest Mac app', '1.1.0'], ['min_macos', 'Oldest Mac app allowed', ''], ['latest_windows', 'Newest Windows app', ''], ['min_windows', 'Oldest Windows app allowed', '']].map(([key, label, value]) => (
      { key: `desktop_${key}`, label, description: 'Three numbers, or empty.', public: true, sensitive: true, consumedBy: 'desktop app', defaultValue: '', value, updatedAt: null, updatedBy: null })),
    { key: 'remote_access_enabled', label: 'Remote access', description: 'Lets browsers reach phones and computers through the relay.', public: true, sensitive: true, consumedBy: 'app 1.18+', defaultValue: true, value: true, updatedAt: now - 3 * D, updatedBy: 'MacBook passkey' },
    { key: 'maintenance_banner', label: 'Maintenance banner', description: 'Shown at the top of the web console when set.', public: true, sensitive: false, consumedBy: 'web console', defaultValue: '', value: '', updatedAt: null, updatedBy: null },
    { key: 'operator_alert_node', label: 'Phone for service alerts', description: 'Your own phone. It gets a notification when the relay or the control API goes down or comes back.', public: false, sensitive: true, consumedBy: 'control backend', defaultValue: '', value: 'C0FFEE' + 'A1'.repeat(29), updatedAt: now - D, updatedBy: 'MacBook passkey' },
    { key: 'min_version_code', label: 'Minimum app version', description: 'Older apps are asked to update.', public: true, sensitive: false, consumedBy: 'app', defaultValue: 100, value: 118, updatedAt: now - 9 * D, updatedBy: 'MacBook passkey' }] },
  '/abuse': { reports: [
    { id: 'r1', created_at: now - 5 * H, link: 'https://easy-storage-relay.onrender.com/#/share/xxxx', category: 'phishing', details: 'Login page imitating a bank.', contact: null, status: 'open', resolved_at: null, resolved_by: null, resolution: null },
    { id: 'r2', created_at: now - 20 * H, link: 'https://easy-storage-relay.onrender.com/#/share/yyyy', category: 'copyright', details: null, contact: 'rights@example.com', status: 'open', resolved_at: null, resolved_by: null, resolution: null }] },
  '/problems': { problems: [
    { kind: 'crash', title: 'Enablit closed unexpectedly', code: 'java.lang.IllegalStateException at com.pratham.cloudstorage.TransferManager.save', count: 4, notes: 1, first_at: now - 3 * D, last_at: now - 2 * H, versions: '1.18,1.17', screens: 'Activity', platforms: 'android' },
    { kind: 'error', title: "Couldn't move your files", code: 'FILES_MOVE NativeFileProblem', count: 11, notes: 2, first_at: now - 2 * D, last_at: now - 30 * 60_000, versions: '1.18,1.0.0', screens: 'Files,files', platforms: 'android,macos' },
    { kind: 'manual', title: 'Written by hand', code: 'MANUAL', count: 1, notes: 1, first_at: now - D, last_at: now - D, versions: '1.18', screens: 'More' }] },
  '/problems/reports': { reports: [
    { id: '1a2b3c4d'.repeat(4), received_at: now - 2 * H, happened_at: now - 2 * H, screen: 'Activity', note: 'It closed while I was sending holiday photos.', app_version_name: '1.18', app_version_code: 18, android_sdk: 35, device: 'vivo V2238', resolved_at: null, resolved_by: null },
    { id: '5e6f7a8b'.repeat(4), received_at: now - 5 * H, happened_at: now - 6 * H, screen: 'Activity', note: null, app_version_name: '1.0.0', app_version_code: null, android_sdk: null, platform: 'macos', device: null, resolved_at: null, resolved_by: null }] },
  ['/problems/reports/' + '1a2b3c4d'.repeat(4)]: { report: { id: '1a2b3c4d'.repeat(4), kind: 'crash', title: 'Enablit closed unexpectedly', code: 'java.lang.IllegalStateException', screen: 'Activity', status: 'open', received_at: now - 2 * H, happened_at: now - 2 * H, note: 'It closed while I was sending holiday photos.', app_version_name: '1.18', app_version_code: 18, android_sdk: 35, device: 'vivo V2238', logs: '09:14:02 APP_START\n09:14:05 TUNNEL_STATUS Connected\n09:15:40 SCREEN Activity\n09:15:41 CRASH java.lang.IllegalStateException' } },
  '/blocklist': { entries: [{ id: 1, kind: 'share', value: 'zz-share-token', reason: 'Phishing (report r0)', created_at: now - 3 * D, created_by: 'MacBook passkey', removed_at: null, removed_by: null },
    { id: 2, kind: 'node', value: 'n_badbad', reason: 'Malware distribution', created_at: now - 12 * D, created_by: 'MacBook passkey', removed_at: null, removed_by: null }] },
  '/credentials': { controlApi: { error: null }, items: [
    { name: 'RELAY_EVENTS_SECRET', purpose: 'Signs relay → control events', location: 'Both Workers + Render', status: 'configured', detail: 'Set on both sides.', rotateDays: 90, rotatedAt: now - 30 * D, rotationDueAt: now + 60 * D },
    { name: 'FCM_SERVICE_ACCOUNT', purpose: 'Sends push notifications', location: 'Admin Worker', status: 'action', detail: 'Key is older than 80 days.', rotateDays: 90, rotatedAt: now - 85 * D, rotationDueAt: now + 5 * D },
    { name: 'GITHUB_TOKEN', purpose: 'Delivery page', location: 'Admin Worker', status: 'optional_missing', detail: 'Delivery page shows public data only.', rotateDays: null, rotatedAt: null, rotationDueAt: null },
    { name: 'TURN_SECRET', purpose: 'TURN credentials for direct connections', location: 'Render', status: 'external', detail: 'Managed in Render.', rotateDays: null, rotatedAt: null, rotationDueAt: null },
    { name: 'ADMIN_SETUP_TOKEN', purpose: 'First passkey only', location: 'Admin Worker', status: 'missing', detail: 'Used and removed.', rotateDays: null, rotatedAt: null, rotationDueAt: null }] },
  '/auth/passkeys': { passkeys: [{ id: 'pk1', name: 'MacBook passkey', deviceType: 'multiDevice', backedUp: true, createdAt: now - 40 * D, lastUsedAt: now - 20 * 60_000, attachment: 'platform', current: true },
    { id: 'pk2', name: 'YubiKey', deviceType: 'singleDevice', backedUp: false, createdAt: now - 39 * D, lastUsedAt: now - 9 * D, attachment: 'cross-platform', current: false }] },
  '/auth/sessions': { sessions: [{ id: 's1', createdAt: now - 20 * 60_000, lastSeenAt: now - 60_000, expiresAt: now + 11 * H, userAgent: 'Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) Chrome/143.0', passkeyName: 'MacBook passkey', current: true },
    { id: 's2', createdAt: now - 5 * H, lastSeenAt: now - 3 * H, expiresAt: now + 7 * H, userAgent: 'Mozilla/5.0 (Linux; Android 15) Chrome/143.0 Mobile', passkeyName: 'YubiKey', current: false }] },
  '/audit': { entries: [{ id: 3, at: now - 20 * 60_000, actor: 'MacBook passkey', action: 'auth.login', target: null, detail: null, outcome: 'ok' },
    { id: 2, at: now - 3 * H, actor: null, action: 'auth.login', target: null, detail: 'Unknown passkey', outcome: 'denied' },
    { id: 1, at: now - 26 * H, actor: 'MacBook passkey', action: 'config.update', target: 'min_version_code', detail: '117 → 118', outcome: 'ok' }] },
};

const AUDIT_FN = `(${String(function audit(label) {
  const ctx = document.createElement('canvas').getContext('2d', { willReadFrequently: true });
  ctx.canvas.width = ctx.canvas.height = 1;
  const parse = (c) => { ctx.clearRect(0, 0, 1, 1); ctx.fillStyle = 'rgba(0,0,0,0)'; ctx.fillStyle = c; ctx.fillRect(0, 0, 1, 1);
    const [r, g, b, a] = ctx.getImageData(0, 0, 1, 1).data; return a === 0 ? [0, 0, 0, 0] : [r, g, b, a / 255]; };
  const over = (t, u) => { const a = t[3] + u[3] * (1 - t[3]); if (!a) return [0, 0, 0, 0]; return [0, 1, 2].map(i => (t[i] * t[3] + u[i] * u[3] * (1 - t[3])) / a).concat(a); };
  const lum = (c) => { const [r, g, b] = c.slice(0, 3).map(v => { v /= 255; return v <= 0.03928 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4; }); return 0.2126 * r + 0.7152 * g + 0.0722 * b; };
  const ratio = (a, b) => { const [x, y] = [lum(a), lum(b)].sort((p, q) => q - p); return (x + 0.05) / (y + 0.05); };
  const pageBg = parse(getComputedStyle(document.body).backgroundColor);
  const base = pageBg[3] ? pageBg : [255, 255, 255, 1];
  const backdrop = (el) => { const layers = []; for (let n = el; n; n = n.parentElement) { const c = parse(getComputedStyle(n).backgroundColor); if (c[3] > 0) { layers.push(c); if (c[3] >= 1) break; } }
    return layers.reverse().reduce((acc, l) => over(l, acc), [...base.slice(0, 3), 1]); };
  const opacity = (el) => { let o = 1; for (let n = el; n; n = n.parentElement) o *= Number(getComputedStyle(n).opacity); return o; };
  const out = []; const seen = new Set();
  const check = (el, text, colour, min) => {
    const bg = backdrop(el); const c = parse(colour); const fg = over([...c.slice(0, 3), c[3] * opacity(el)], bg); const r = ratio(fg, bg);
    const key = text + colour + bg.join();
    if (r + 1e-6 < min && !seen.has(key)) { seen.add(key); out.push(`${label}: ${Math.round(r * 100) / 100}:1 < ${min}:1 "${text.slice(0, 50)}" (${el.className || el.tagName.toLowerCase()})`); }
  };
  const walker = document.createTreeWalker(document.body, NodeFilter.SHOW_TEXT);
  for (let t = walker.nextNode(); t; t = walker.nextNode()) {
    const text = (t.textContent || '').trim(); const el = t.parentElement; if (!text || !el) continue;
    const s = getComputedStyle(el); const r = el.getBoundingClientRect();
    if (!r.width || !r.height || s.visibility === 'hidden') continue;
    if (el.closest('[aria-hidden="true"], .sr-only, script, style, svg')) continue;
    if (el.closest('button:disabled, input:disabled, select:disabled, textarea:disabled, [aria-disabled="true"]')) continue;
    const size = parseFloat(s.fontSize); const large = size >= 24 || (size >= 18.66 && Number(s.fontWeight) >= 700);
    check(el, text, s.color, large ? 3 : 4.5);
  }
  for (const i of document.querySelectorAll('input[placeholder], textarea[placeholder]')) {
    if (!i.getBoundingClientRect().width || i.disabled || i.value) continue;
    check(i, `placeholder: ${i.getAttribute('placeholder')}`, getComputedStyle(i, '::placeholder').color, 4.5);
  }
  return out;
})})`;

const { chromium } = createRequire(join(root, 'ui/package.json'))('playwright');
const browser = await chromium.launch({ channel: process.env.PLAYWRIGHT_CHANNEL || undefined });
const findings = [];
const sent = []; // What the Remote config page sends when a computer version is typed in, and when it is emptied.
const pages = [['signin', '/'], ['overview', '/'], ['relay', '/relay'], ['phones', '/fleet'], ['computers', '/fleet'], ['delivery', '/project'], ['notifications', '/notifications'],
  ['config', '/config'], ['abuse', '/abuse'], ['problems', '/problems'], ['credentials', '/credentials'], ['security', '/security'], ['audit', '/audit']];
for (const theme of ['light', 'dark']) {
  for (const [name, path] of pages) {
    const context = await browser.newContext({ viewport: { width: 1360, height: 900 } });
    const page = await context.newPage();
    await page.addInitScript((t) => localStorage.setItem('esc-theme', t), theme);
    await page.route('**/api/**', (route) => {
      const url = new URL(route.request().url());
      const p = url.pathname.replace(/^\/api/, '');
      if (route.request().method() === 'PUT') { sent.push(`${p} ${route.request().postData()}`); return route.fulfill({ json: { ok: true } }); }
      if (p === '/auth/state') return route.fulfill({ json: auth(name !== 'signin') });
      if (p.startsWith('/relay')) return route.fulfill({ json: relaySeries(url.searchParams.get('range') || '24h') });
      const body = (p === '/fleet' && url.searchParams.get('kind') === 'computers' ? computers : responses[p]) ?? (p.startsWith('/notifications/c') ? { deliveries: [] } : null);
      return body ? route.fulfill({ json: body }) : route.fulfill({ status: 404, json: { error: 'not_found' } });
    });
    await page.goto(base + path);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(300);
    if (name === 'computers') { await page.getByRole('button', { name: /^Computers/ }).click(); await page.getByText('Windows 11').first().waitFor(); }
    if (name === 'config' && theme === 'light') {
      const newest = page.getByRole('textbox', { name: 'Newest Mac app' }); const save = newest.locator('..').getByRole('button', { name: 'Save' });
      for (const typed of [' 1.2.0 ', '']) { await newest.fill(typed); await Promise.all([page.waitForResponse((r) => r.request().method() === 'PUT'), save.click()]); await page.waitForTimeout(100); }
    }
    if (name === 'problems') {
      await page.getByRole('button', { name: 'Open', exact: true }).nth(1).click();
      await page.getByRole('button', { name: 'Show log' }).first().click();
      await page.waitForTimeout(200);
    }
    if (shots) await page.screenshot({ path: join(shots, `${name}-${theme}.png`), fullPage: true });
    findings.push(...await page.evaluate(`${AUDIT_FN}(${JSON.stringify(`${name} ${theme}`)})`));
    await context.close();
  }
}
await browser.close();
server.close();
const expected = ['1.2.0', ''].map((value) => `/config/desktop_latest_macos ${JSON.stringify({ value })}`);
if (JSON.stringify(sent) !== JSON.stringify(expected)) findings.push(`Remote config sent ${JSON.stringify(sent)}`);
console.log(findings.length ? `Dashboard: ${findings.length} problem(s)\n- ${findings.join('\n- ')}` : `Dashboard contrast passed: ${pages.length} pages x 2 themes.`);
process.exit(findings.length ? 1 : 0);
