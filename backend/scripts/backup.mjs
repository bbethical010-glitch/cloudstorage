#!/usr/bin/env node
// Backs up the control database and proves that the copy can be restored.
//   npm --prefix backend run db:backup              the live database (uses your wrangler sign-in; only reads it)
//   npm --prefix backend run db:backup -- --local   the local development database
//   npm --prefix backend run db:backup -- --check <file.sql>   only checks a backup you already have
//
// Backups hold push tokens, abuse reports, sign-ups (email addresses and phone numbers) and the passkeys' public keys: they stay in backend/backups/ (ignored by git)
// and are readable by you only. Cloudflare's own Time Travel covers the last days; these cover anything older, or a lost account.
import { execFileSync } from 'node:child_process';
import { chmodSync, mkdirSync, readdirSync, readFileSync, rmSync, statSync } from 'node:fs';
import { dirname, join, relative } from 'node:path';
import { fileURLToPath } from 'node:url';
import { DatabaseSync } from 'node:sqlite';

const backend = join(dirname(fileURLToPath(import.meta.url)), '..');
const folder = join(backend, 'backups');
const KEEP = 12;

/** Restores the file into a new, empty database in memory and compares it with what the migrations say must be there. */
export function checkBackup(file) {
  const db = new DatabaseSync(':memory:');
  try {
    db.exec(readFileSync(file, 'utf8'));
    const problems = db.prepare('PRAGMA integrity_check').all().map((r) => Object.values(r)[0]).filter((v) => v !== 'ok');
    if (problems.length) throw new Error(`The restored database is damaged: ${problems[0]}`);
    const objects = (type) => db.prepare("SELECT name FROM sqlite_master WHERE type = ? AND name NOT LIKE 'sqlite_%' AND name NOT LIKE '_cf_%' ORDER BY name").all(type).map((r) => r.name);
    const restored = objects('table');
    const applied = restored.includes('d1_migrations') ? db.prepare('SELECT name FROM d1_migrations ORDER BY id').all().map((r) => r.name) : [];
    if (!applied.length) throw new Error('The backup has no record of its migrations, so it is not a copy of this database.');

    // The same migrations on a second empty database give the tables and indexes the backup must contain.
    const expected = new DatabaseSync(':memory:');
    for (const name of applied) expected.exec(readFileSync(join(backend, 'migrations', name), 'utf8'));
    for (const type of ['table', 'index']) {
      const names = expected.prepare("SELECT name FROM sqlite_master WHERE type = ? AND name NOT LIKE 'sqlite_%'").all(type).map((r) => r.name);
      const missing = names.filter((n) => !objects(type).includes(n));
      if (missing.length) throw new Error(`Missing after the restore: ${type} ${missing.join(', ')}`);
    }
    expected.close();
    const rows = Object.fromEntries(restored.map((t) => [t, db.prepare(`SELECT COUNT(*) AS n FROM "${t}"`).get().n]));
    return { migrations: applied.length, rows };
  } finally {
    db.close();
  }
}

const wrangler = (args) =>
  execFileSync(join(backend, 'node_modules/.bin/wrangler'), args, { cwd: backend, stdio: ['inherit', 'pipe', 'inherit'], encoding: 'utf8', env: { ...process.env, WRANGLER_HIDE_BANNER: 'true' } });

/** Row counts of the database itself, to compare with the restored copy. */
function liveCounts(where, tables) {
  const sql = tables.map((t) => `SELECT '${t}' AS t, COUNT(*) AS n FROM "${t}"`);
  const out = {};
  // D1 allows only a few parts in one compound SELECT.
  for (let i = 0; i < sql.length; i += 5) {
    const answer = JSON.parse(wrangler(['d1', 'execute', 'CONTROL_DB', ...where, '-c', 'wrangler.admin.jsonc', '--json', '--command', sql.slice(i, i + 5).join(' UNION ALL ')]));
    for (const row of answer[0].results) out[row.t] = row.n;
  }
  return out;
}

function main(args) {
  if (args[0] === '--check') {
    if (!args[1]) throw new Error('Name the backup file to check.');
    return report(args[1], checkBackup(args[1]));
  }
  const local = args.includes('--local');
  const where = local ? ['--local', '--persist-to', '.wrangler/state'] : ['--remote'];
  mkdirSync(folder, { recursive: true, mode: 0o700 });
  const file = join(folder, `${local ? 'local' : 'control'}-${new Date().toISOString().replace(/[:.]/g, '-')}.sql`);
  wrangler(['d1', 'export', 'CONTROL_DB', local ? '--local' : '--remote', '-y', '-c', 'wrangler.admin.jsonc', '--output', file]);
  chmodSync(file, 0o600);
  const result = checkBackup(file);
  // A phone may check in between the export and the count, so a few rows more in the live database are fine. Fewer are
  // fine too (the hourly clean-up). A table that came out empty although it has rows is not.
  const live = liveCounts(where, Object.keys(result.rows));
  const lost = Object.keys(live).filter((t) => live[t] > 5 && result.rows[t] < live[t] * 0.9);
  if (lost.length) throw new Error(`Rows are missing from the backup: ${lost.map((t) => `${t} ${result.rows[t]} of ${live[t]}`).join(', ')}`);
  report(file, result);
  if (!local) {
    const old = readdirSync(folder).filter((n) => /^control-.*\.sql$/.test(n)).sort().slice(0, -KEEP);
    for (const name of old) rmSync(join(folder, name));
    if (old.length) console.log(`Removed ${old.length} backup(s) older than the newest ${KEEP}.`);
  }
}

function report(file, { migrations, rows }) {
  const total = Object.values(rows).reduce((a, b) => a + b, 0);
  console.log(`Restored and checked: ${relative(process.cwd(), file)} (${(statSync(file).size / 1024).toFixed(0)} KB)`);
  console.log(`  ${migrations} migrations, ${Object.keys(rows).length} tables, ${total} rows. Phones: ${rows.nodes ?? 0}, blocklist: ${rows.blocklist ?? 0}, abuse reports: ${rows.abuse_reports ?? 0}.`);
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  try {
    main(process.argv.slice(2));
  } catch (error) {
    console.error(`BACKUP FAILED: ${error.message}`);
    process.exit(1);
  }
}
