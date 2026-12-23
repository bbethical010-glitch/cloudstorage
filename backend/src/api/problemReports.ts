import { parsePlatform } from '../shared/platform';

/**
 * Reports from the app's "Report this problem". Open on purpose: something may be wrong with the very key or clock a
 * signature needs, and a report should not say whose phone it came from. Size, rate and number are limited instead.
 */
export const REPORT_MAX_BODY = 96 * 1024;
export const REPORTS_PER_HOUR = 20;
/** For everyone together. With 90 days of keeping them, this bounds what a flood can store. */
export const REPORTS_PER_DAY = 300;

const KINDS = new Set(['error', 'crash', 'manual']);

/** The app already leaves these out. Checked again here, since anyone can send to this address. */
const clean = (text: string) =>
  text
    .replace(/\b[a-f0-9]{64}\b/gi, '[phone code]')
    .replace(/\bBearer\s+\S+/gi, 'Bearer [removed]')
    // Control and direction characters could disguise a line on the dashboard.
    .replace(/[\u0000-\u0008\u000b-\u001f\u007f-\u009f\u200b-\u200f\u202a-\u202e\u2066-\u2069]/g, '');

const text = (value: unknown, max: number) => (typeof value === 'string' ? clean(value).trim().slice(0, max) : '');
const int = (value: unknown, min: number, max: number) =>
  typeof value === 'number' && Number.isInteger(value) && value >= min && value <= max ? value : null;

/** The insert for a report, or null when it isn't one. */
export function problemReportStatement(db: D1Database, body: Record<string, unknown>, now: number): D1PreparedStatement | null {
  const id = typeof body.id === 'string' && /^[a-f0-9]{32}$/.test(body.id) ? body.id : null;
  const kind = typeof body.kind === 'string' && KINDS.has(body.kind) ? body.kind : null;
  const title = text(body.title, 120);
  if (!id || !kind || !title) return null;
  return db
    .prepare(
      `INSERT INTO problem_reports (id, received_at, happened_at, kind, title, code, screen, note, app_version_name, app_version_code, android_sdk, device, logs, platform)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14) ON CONFLICT(id) DO NOTHING`,
    )
    .bind(
      id,
      now,
      int(body.happenedAt, now - 30 * 24 * 60 * 60_000, now) ?? now,
      kind,
      title,
      text(body.code, 200) || 'unknown',
      text(body.screen, 40) || 'unknown',
      text(body.note, 1000) || null,
      text(body.appVersionName, 40) || null,
      int(body.appVersionCode, 0, 2_000_000_000),
      int(body.androidSdk, 1, 100),
      text(body.device, 100) || null,
      text(body.logs, 64 * 1024),
      // Never a reason to lose a report: what isn't known is kept as unknown.
      parsePlatform(body.platform),
    );
}
