import { configValue } from '../shared/config';

/** A response slower than this is treated as the Render free instance waking up. */
export const COLD_START_THRESHOLD_MS = 8_000;
const STATUS_TIMEOUT_MS = 60_000;
const METRICS_TIMEOUT_MS = 15_000;

const COUNTERS = {
  requests: 'relay_requests_total',
  streamedBytes: 'relay_streamed_bytes_total',
  rejectedRequests: 'relay_rejected_requests_total',
  rejectedConnections: 'relay_rejected_connections_total',
  capacityRejections: 'relay_capacity_rejections_total',
  bodyRejections: 'relay_request_body_rejections_total',
  timeouts: 'relay_timeouts_total',
} as const;

export function parseMetrics(text: string): Record<string, number> {
  const out: Record<string, number> = {};
  for (const line of text.split('\n')) {
    const match = /^([a-z_][a-z0-9_]*)\s+(-?\d+(?:\.\d+)?)\s*$/i.exec(line.trim());
    if (match) out[match[1]] = Number(match[2]);
  }
  return out;
}

/** Delta of a monotonic counter; a smaller value means the process restarted and counted from zero. */
export function counterDelta(current: number | undefined, previous: number | undefined): { delta: number | null; reset: boolean } {
  if (current === undefined) return { delta: null, reset: false };
  if (previous === undefined) return { delta: null, reset: false };
  if (current < previous) return { delta: current, reset: true };
  return { delta: current - previous, reset: false };
}

export interface ProbeResult {
  at: number;
  ok: boolean;
  httpStatus: number | null;
  latencyMs: number | null;
  coldStart: boolean;
  restarted: boolean;
  error: string | null;
}

export async function probeRelay(
  db: D1Database,
  relayBaseUrl: string,
  trigger: 'cron' | 'manual',
  fetcher: typeof fetch = fetch,
  now = Date.now(),
  coldStartThresholdMs = COLD_START_THRESHOLD_MS,
): Promise<ProbeResult> {
  const base = relayBaseUrl.replace(/\/+$/, '');
  const started = Date.now();
  let httpStatus: number | null = null;
  let status: Record<string, unknown> | null = null;
  let error: string | null = null;
  try {
    const res = await fetcher(`${base}/api/relay/status`, {
      headers: { accept: 'application/json', 'user-agent': 'easy-storage-control-probe' },
      signal: AbortSignal.timeout(STATUS_TIMEOUT_MS),
    });
    httpStatus = res.status;
    const text = await res.text();
    try {
      status = JSON.parse(text);
    } catch {
      error = `status endpoint returned non-JSON (${res.status})`;
    }
    if (!res.ok && !error) error = `status endpoint returned ${res.status}`;
  } catch (e) {
    error = e instanceof Error && e.name === 'TimeoutError' ? 'timed out after 60 s' : 'unreachable';
  }
  const latencyMs = Date.now() - started;

  let metrics: Record<string, number> | null = null;
  if (status) {
    try {
      const res = await fetcher(`${base}/metrics`, {
        headers: { 'user-agent': 'easy-storage-control-probe' },
        signal: AbortSignal.timeout(METRICS_TIMEOUT_MS),
      });
      if (res.ok) metrics = parseMetrics(await res.text());
    } catch {
      // Status alone is still a useful sample.
    }
  }

  const previous = await db
    .prepare('SELECT metrics FROM relay_samples WHERE metrics IS NOT NULL ORDER BY at DESC LIMIT 1')
    .first<{ metrics: string }>();
  const prevMetrics: Record<string, number> = previous ? JSON.parse(previous.metrics) : {};

  let countersReset = false;
  const delta = (name: string) => {
    const d = counterDelta(metrics?.[name], prevMetrics[name]);
    if (d.reset) countersReset = true;
    return d.delta;
  };
  const dRequests = metrics ? delta(COUNTERS.requests) : null;
  const dBytes = metrics ? delta(COUNTERS.streamedBytes) : null;
  const rejectionParts = metrics
    ? [COUNTERS.rejectedRequests, COUNTERS.rejectedConnections, COUNTERS.capacityRejections, COUNTERS.bodyRejections].map(delta)
    : [];
  const dRejections = rejectionParts.length && rejectionParts.every((v) => v !== null) ? rejectionParts.reduce((a, b) => a! + b!, 0) : null;
  const dTimeouts = metrics ? delta(COUNTERS.timeouts) : null;

  const ok = Boolean(status) && httpStatus !== null && httpStatus < 500;
  const coldStart = ok && latencyMs >= coldStartThresholdMs;
  // A free instance that slept and woke for this probe also starts its counters from zero; that is a
  // wake-up, not an unexpected restart. Only a reset on a warm probe counts as a restart.
  const restarted = countersReset && !coldStart;
  const num = (v: unknown) => (typeof v === 'number' && Number.isFinite(v) ? v : null);

  await db
    .prepare(
      `INSERT INTO relay_samples (at, ok, http_status, latency_ms, cold_start, restarted, ready, degraded_reasons,
         connected_nodes, connected_browsers, pending_requests, active_streams, metrics,
         d_requests, d_streamed_bytes, d_rejections, d_timeouts, error, trigger)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13, ?14, ?15, ?16, ?17, ?18, ?19)
       ON CONFLICT(at) DO NOTHING`,
    )
    .bind(
      now,
      ok ? 1 : 0,
      httpStatus,
      latencyMs,
      coldStart ? 1 : 0,
      restarted ? 1 : 0,
      status ? (status.ready === true ? 1 : 0) : null,
      status && Array.isArray(status.degradedReasons) ? JSON.stringify(status.degradedReasons.slice(0, 10)) : null,
      num(status?.connectedNodes),
      num(status?.connectedBrowsers),
      num(status?.pendingRequests),
      num(status?.activeStreams),
      metrics ? JSON.stringify(metrics) : null,
      dRequests,
      dBytes,
      dRejections,
      dTimeouts,
      error,
      trigger,
    )
    .run();

  return { at: now, ok, httpStatus, latencyMs, coldStart, restarted, error };
}

export async function probeIsDue(db: D1Database, now = Date.now()): Promise<{ due: boolean; intervalMinutes: number; lastAt: number | null }> {
  const intervalMinutes = await configValue<number>(db, 'relay_probe_interval_minutes');
  const last = await db.prepare("SELECT MAX(at) AS at FROM relay_samples WHERE trigger = 'cron'").first<{ at: number | null }>();
  const lastAt = last?.at ?? null;
  // One minute of slack so a 5-minute cron doesn't drift past a 5-minute interval.
  let due = lastAt === null || now - lastAt >= intervalMinutes * 60_000 - 60_000;
  // After a failure it asks again on the next run, to tell an outage from one lost request and to notice the recovery.
  if (!due && lastAt !== null && now - lastAt >= 4 * 60_000) {
    const latest = await db.prepare('SELECT ok FROM relay_samples ORDER BY at DESC LIMIT 1').first<{ ok: number }>();
    due = latest?.ok === 0;
  }
  return { due, intervalMinutes, lastAt };
}
