/**
 * After a direct (WebRTC) attempt falls back to the relay, the console retries the direct path only a
 * few times, with long gaps, and then stays on the relay until a manual reconnect, a new phone session,
 * or a successful direct connection. Before this, the failed peer connection kept restarting ICE every
 * few seconds for as long as the console was open (device run 2026-12-10: hundreds of attempts).
 */
export const DIRECT_RETRY_DELAYS_MS: readonly number[] = [60_000, 120_000, 240_000];

/** Delay before the next direct attempt after `failures` earlier fallbacks, or null to stop retrying. */
export function nextDirectRetryDelay(failures: number): number | null {
  return Number.isInteger(failures) && failures >= 0 && failures < DIRECT_RETRY_DELAYS_MS.length
    ? DIRECT_RETRY_DELAYS_MS[failures]
    : null;
}
