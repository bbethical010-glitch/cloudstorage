import { configValue } from '../shared/config';
import type { AdminEnv } from '../shared/env';
import { parseServiceAccount, serviceAccountProblem } from '../shared/googleAuth';
import { PlayClient, PlayError, type ListedRelease, type TrackRelease } from '../shared/googlePlay';
import { audit } from '../shared/store';

/**
 * Google Play sync. Play sends no signal when a release goes live, so its own cron asks. When a version is rolled out to
 * everyone it is announced once to phones on older versions, and, only if the owner switched on "Require this update",
 * it becomes the minimum version, also once.
 *
 * "Published" is not enough for either: it also covers a release that 5% of people get, or a halted one.
 */
export const PLAY_CRON = '3,18,33,48 * * * *';
/** Google says changes can take several hours to reach people, so phones are told only after this long at full rollout. */
export const ANNOUNCE_AFTER_MS = 3 * 60 * 60_000;
/** Longer before older versions are locked out: a phone whose Play Store lags would have nothing to update to. */
export const REQUIRE_AFTER_MS = 24 * 60 * 60_000;
/** When nothing is pending, how often the rollout is read again to notice a halted release. */
export const RECHECK_MS = 6 * 60 * 60_000;
export const PLAY_ACTOR = 'Google Play sync';

export type ReleaseState = 'not_sent' | 'in_review' | 'approved' | 'rejected' | 'queued' | 'published' | 'rolling_out' | 'halted' | 'live' | 'replaced';

export interface ReleaseRow {
  version_code: number;
  name: string | null;
  state: ReleaseState;
  rollout: number | null;
  several_versions: number;
  first_seen_at: number;
  live_since: number | null;
  announcement: 'sent' | 'baseline' | 'off' | 'no_push' | null;
  campaign_id: string | null;
  required_requested_at: number | null;
  required_requested_by: string | null;
  required_at: number | null;
}

export interface SyncMeta {
  checkedAt: number | null;
  succeededAt: number | null;
  rolloutReadAt: number | null;
  /** The version that was already live when the sync began was noted, not announced. */
  begun: boolean;
  error: string | null;
}

const NO_META: SyncMeta = { checkedAt: null, succeededAt: null, rolloutReadAt: null, begun: false, error: null };

export async function readMeta(db: D1Database): Promise<SyncMeta> {
  const row = await db.prepare("SELECT value FROM admin_meta WHERE key = 'play_sync'").first<{ value: string }>();
  return row ? { ...NO_META, ...(JSON.parse(row.value) as Partial<SyncMeta>) } : NO_META;
}

async function writeMeta(db: D1Database, meta: SyncMeta, now: number): Promise<void> {
  await db
    .prepare("INSERT INTO admin_meta (key, value, updated_at) VALUES ('play_sync', ?1, ?2) ON CONFLICT(key) DO UPDATE SET value = ?1, updated_at = ?2")
    .bind(JSON.stringify(meta), now)
    .run();
}

export async function readReleases(db: D1Database): Promise<ReleaseRow[]> {
  return (await db.prepare('SELECT * FROM play_releases ORDER BY version_code DESC LIMIT 50').all<ReleaseRow>()).results;
}

/** The newest version that everyone can get right now, as last read. */
export function newestLive(rows: ReleaseRow[]): ReleaseRow | null {
  return rows.filter((r) => r.state === 'live').reduce<ReleaseRow | null>((best, r) => (!best || r.version_code > best.version_code ? r : best), null);
}

interface Seen {
  versionCode: number;
  name: string | null;
  state: ReleaseState;
  rollout: number | null;
  severalVersions: boolean;
}

/** One entry per version. [track] is null when the rollout wasn't read this time. */
export function releasesSeen(listed: ListedRelease[], track: TrackRelease[] | null, before: Map<number, ReleaseRow>): Seen[] {
  const byCode = new Map<number, ListedRelease[]>();
  for (const r of listed) if (r.lifecycle !== 'draft' && r.lifecycle !== 'unknown') byCode.set(r.versionCode, [...(byCode.get(r.versionCode) ?? []), r]);
  return [...byCode].map(([versionCode, entries]) => {
    const base = { versionCode, name: entries.find((e) => e.name)?.name ?? null, severalVersions: entries.some((e) => e.severalVersions) };
    const waiting = entries.find((e) => e.lifecycle !== 'published');
    if (!entries.some((e) => e.lifecycle === 'published')) return { ...base, state: waiting!.lifecycle as ReleaseState, rollout: null };
    if (!track) {
      const known = before.get(versionCode);
      const kept = known && (known.state === 'live' || known.state === 'rolling_out' || known.state === 'halted') ? known : null;
      return { ...base, state: kept?.state ?? 'published', rollout: kept?.rollout ?? null };
    }
    const release = track.find((t) => t.versionCode === versionCode);
    if (release?.status === 'halted') return { ...base, state: 'halted', rollout: release.userFraction };
    if (release?.status === 'inProgress') return { ...base, state: 'rolling_out', rollout: release.userFraction };
    // The track shows what was asked for. While part of that still waits for review, not everyone has it.
    if (release?.status === 'completed') return waiting ? { ...base, state: 'rolling_out', rollout: null } : { ...base, state: 'live', rollout: null };
    return { ...base, state: 'published', rollout: null };
  });
}

function rolloutNeeded(listed: ListedRelease[], rows: ReleaseRow[], meta: SyncMeta, now: number): boolean {
  const published = listed.filter((r) => r.lifecycle === 'published').map((r) => r.versionCode);
  if (!published.length) return false;
  const newest = rows.find((r) => r.version_code === Math.max(...published));
  if (!newest || newest.state !== 'live' || newest.live_since === null) return true;
  const liveFor = now - newest.live_since;
  if (!newest.several_versions && newest.announcement === null && liveFor >= ANNOUNCE_AFTER_MS) return true;
  if (!newest.several_versions && liveFor >= REQUIRE_AFTER_MS && rows.some((r) => r.required_requested_at !== null && r.required_at === null)) return true;
  return meta.rolloutReadAt === null || now - meta.rolloutReadAt >= RECHECK_MS;
}

export type SyncResult = { status: 'off' } | { status: 'ok'; announced: number | null; required: number | null } | { status: 'failed'; error: string };

export async function runPlaySync(
  env: Pick<AdminEnv, 'CONTROL_DB' | 'PLAY_SERVICE_ACCOUNT' | 'PLAY_PACKAGE_NAME' | 'FCM_SERVICE_ACCOUNT'>,
  fetcher: typeof fetch = fetch,
  now = Date.now(),
): Promise<SyncResult> {
  const db = env.CONTROL_DB;
  if (!env.PLAY_SERVICE_ACCOUNT) return { status: 'off' };
  const meta = await readMeta(db);
  const fail = async (error: string): Promise<SyncResult> => {
    await writeMeta(db, { ...meta, checkedAt: now, error }, now);
    return { status: 'failed', error };
  };
  const sa = parseServiceAccount(env.PLAY_SERVICE_ACCOUNT);
  if (!sa) return fail(`PLAY_SERVICE_ACCOUNT can't be used: ${serviceAccountProblem(env.PLAY_SERVICE_ACCOUNT, 'PLAY_SERVICE_ACCOUNT')}`);

  const before = await readReleases(db);
  let listed: ListedRelease[];
  let track: TrackRelease[] | null = null;
  try {
    const play = new PlayClient(sa, env.PLAY_PACKAGE_NAME, fetcher, now);
    listed = await play.listReleases();
    if (rolloutNeeded(listed, before, meta, now)) track = await play.readTrack();
  } catch (e) {
    if (!(e instanceof PlayError)) throw e;
    return fail(e.message);
  }

  const seen = releasesSeen(listed, track, new Map(before.map((r) => [r.version_code, r])));
  // An empty answer is no reason to forget what was known.
  if (seen.length) {
    await db.batch([
      ...seen.map((r) =>
        db
          .prepare(
            `INSERT INTO play_releases (version_code, name, state, rollout, several_versions, first_seen_at, live_since)
             VALUES (?1, ?2, ?3, ?4, ?5, ?6, CASE WHEN ?3 = 'live' THEN ?6 END)
             ON CONFLICT(version_code) DO UPDATE SET name = ?2, state = ?3, rollout = ?4, several_versions = ?5,
               live_since = CASE WHEN ?3 = 'live' THEN COALESCE(live_since, ?6) END`,
          )
          .bind(r.versionCode, r.name, r.state, r.rollout, r.severalVersions ? 1 : 0, now),
      ),
      db
        .prepare("UPDATE play_releases SET state = 'replaced', rollout = NULL, live_since = NULL WHERE version_code NOT IN (SELECT value FROM json_each(?1))")
        .bind(JSON.stringify(seen.map((r) => r.versionCode))),
    ]);
  }

  let begun = meta.begun;
  let announced: number | null = null;
  let required: number | null = null;
  // Act only on a rollout that was read just now.
  const live = track ? newestLive(await readReleases(db)) : null;
  if (live && !begun) {
    await db.prepare("UPDATE play_releases SET announcement = 'baseline' WHERE version_code <= ?1 AND announcement IS NULL").bind(live.version_code).run();
    live.announcement ??= 'baseline';
    begun = true;
  }
  if (live && live.live_since !== null && !live.several_versions) {
    const liveFor = now - live.live_since;
    if (liveFor >= REQUIRE_AFTER_MS) required = await applyRequirement(db, live.version_code, now);
    if (liveFor >= ANNOUNCE_AFTER_MS && live.announcement === null && (await announce(env, live.version_code, now))) announced = live.version_code;
  }
  await writeMeta(db, { checkedAt: now, succeededAt: now, rolloutReadAt: track ? now : meta.rolloutReadAt, begun, error: null }, now);
  return { status: 'ok', announced, required };
}

/**
 * Raises the minimum to the newest version the owner asked to require, once everyone can get it or something newer.
 * It never lowers the minimum, and never repeats: a minimum the owner lowers afterwards stays lowered.
 */
async function applyRequirement(db: D1Database, liveVersion: number, now: number): Promise<number | null> {
  const row = await db
    .prepare('SELECT MAX(version_code) AS code FROM play_releases WHERE version_code <= ?1 AND required_requested_at IS NOT NULL AND required_at IS NULL')
    .bind(liveVersion)
    .first<{ code: number | null }>();
  const code = row?.code ?? null;
  if (code === null) return null;
  const minBefore = await configValue<number>(db, 'min_app_version_code');
  const [, marked] = await db.batch([
    db
      .prepare(
        `INSERT INTO config (key, value, updated_at, updated_by)
         SELECT 'min_app_version_code', ?1, ?2, ?3
         WHERE EXISTS (SELECT 1 FROM play_releases WHERE version_code = ?4 AND required_requested_at IS NOT NULL AND required_at IS NULL)
         ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at, updated_by = excluded.updated_by
           WHERE CAST(config.value AS INTEGER) < CAST(excluded.value AS INTEGER)`,
      )
      .bind(JSON.stringify(code), now, PLAY_ACTOR, code),
    db
      .prepare('UPDATE play_releases SET required_at = ?2 WHERE version_code <= ?1 AND required_requested_at IS NOT NULL AND required_at IS NULL')
      .bind(code, now),
  ]);
  if (!marked.meta.changes) return null;
  await audit(db, { actor: PLAY_ACTOR, action: 'play.require', target: String(code), detail: `Minimum version ${minBefore} → ${Math.max(minBefore, code)}`, outcome: 'ok' }, now);
  return code;
}

/** [required]: this version is the minimum already, or becomes it soon because the owner asked for that. */
export function announcementText(required: 'now' | 'soon' | null): { title: string; body: string } {
  if (required === 'now') return { title: 'Time to update Enablit', body: 'You need the new version to keep using the app. Open Enablit to update. Your files stay where they are.' };
  if (required === 'soon') return { title: 'Time to update Enablit', body: 'You will soon need the new version to keep using the app. Open Enablit to update. Your files stay where they are.' };
  return { title: 'A new version of Enablit is ready', body: 'Open Enablit to update. Your cloud switches off for a moment while it does.' };
}

/** Queues the notification for phones on older versions; the campaign cron sends it. True if this call queued it. */
async function announce(env: Pick<AdminEnv, 'CONTROL_DB' | 'FCM_SERVICE_ACCOUNT'>, version: number, now: number): Promise<boolean> {
  const db = env.CONTROL_DB;
  const on = await configValue<boolean>(db, 'play_announcements_enabled');
  const reason = !on ? 'off' : !parseServiceAccount(env.FCM_SERVICE_ACCOUNT) ? 'no_push' : null;
  if (reason) {
    // Decided for good, so switching it on later doesn't send old news.
    await db.prepare('UPDATE play_releases SET announcement = ?2 WHERE version_code = ?1 AND announcement IS NULL').bind(version, reason).run();
    return false;
  }
  const minimum = await configValue<number>(db, 'min_app_version_code');
  const asked = await db.prepare('SELECT 1 AS n FROM play_releases WHERE version_code <= ?1 AND version_code > ?2 AND required_requested_at IS NOT NULL AND required_at IS NULL').bind(version, minimum).first();
  const text = announcementText(minimum >= version ? 'now' : asked ? 'soon' : null);
  const id = `play-${version}`;
  const [, marked] = await db.batch([
    db
      .prepare(
        `INSERT OR IGNORE INTO notification_campaigns (id, created_at, created_by, title, body, channel, priority, audience, status, scheduled_for, total)
         SELECT ?1, ?2, ?3, ?4, ?5, 'announcements', 'normal', ?6, 'scheduled', ?2, 0
         WHERE EXISTS (SELECT 1 FROM play_releases WHERE version_code = ?7 AND announcement IS NULL)`,
      )
      .bind(id, now, PLAY_ACTOR, text.title, text.body, JSON.stringify({ type: 'filter', maxVersionCode: version - 1 }), version),
    db.prepare("UPDATE play_releases SET announcement = 'sent', campaign_id = ?2 WHERE version_code = ?1 AND announcement IS NULL").bind(version, id),
  ]);
  if (!marked.meta.changes) return false;
  await audit(db, { actor: PLAY_ACTOR, action: 'play.announce', target: String(version), detail: text.title, outcome: 'ok' }, now);
  return true;
}
