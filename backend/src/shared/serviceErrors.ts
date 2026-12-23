/**
 * Failures inside the Workers, counted per kind. Workers Logs keep the details for a few days; this keeps what the
 * dashboard and the alerts need. Never throws: a failure to note a failure must not hide the first one.
 */
export async function recordServiceError(
  db: D1Database,
  source: 'api' | 'admin' | 'job',
  route: string,
  error: unknown,
  now = Date.now(),
): Promise<void> {
  const name = error instanceof Error ? error.name : 'Error';
  // Long hex or base64 runs could be a node ID, a token or a key.
  const message = (error instanceof Error ? error.message : 'unknown').replace(/[A-Za-z0-9_-]{24,}/g, '…').slice(0, 160);
  console.error(`SERVICE_ERROR source=${source} route=${route} ${name}: ${message}`);
  try {
    await db
      .prepare(
        `INSERT INTO service_errors (key, source, route, message, first_at, last_at) VALUES (?1, ?2, ?3, ?4, ?5, ?5)
         ON CONFLICT(key) DO UPDATE SET count = count + 1, message = ?4, last_at = ?5`,
      )
      .bind(`${source} ${route} ${name}`, source, route, message, now)
      .run();
  } catch {
    // The database itself may be what failed.
  }
}
