const LEGACY_UPLOAD_PATH = /^\/api\/(upload_chunk|upload_complete|folder_manifest|folder_complete|upload\/archive(?:\/chunk)?)(?:$|\/)/;

/**
 * Size of each v1 upload chunk. The relay forwards every chunk through an authenticated
 * streaming bridge (never Base64-buffered), so the chunk size is not limited by
 * RELAY_MAX_BUFFERED_REQUEST_BYTES.
 *
 * 5 MiB is device-verified (2026-12-07, vivo / Android 16, via Render): 1, 3 and 7 MiB uploads
 * pass with the screen on, and 7 MiB passes with the screen off once the host holds a wake lock
 * and is exempt from battery optimization. The earlier 3/7 MiB RELAY_TRANSPORT_RESET came from
 * the phone freezing the app, not from request size, so a temporary 1 MiB containment was reverted.
 */
export const RELAY_SAFE_UPLOAD_CHUNK_BYTES = 5 * 1024 * 1024;

/** The most that starts over the relay when it could go straight to the device, as for downloads (DIRECT_FIRST.md). */
export const RELAY_MOST_BYTES = 64 * 1024 * 1024;

/** One part of a verified upload: the only thing the app takes with PUT over a direct link. */
export const UPLOAD_PART_PATH = /^\/api\/uploads\/v1\/[a-f0-9]{64}\/chunk$/;

export function isLegacyUploadPath(path: string): boolean {
  return LEGACY_UPLOAD_PATH.test(path) || (path.startsWith('/api/uploads/') && !path.startsWith('/api/uploads/v1/'));
}

export function assertVersionedUploadPath(path: string): void {
  if (isLegacyUploadPath(path)) throw new Error('UPLOAD_CONTRACT_V1_REQUIRED');
}
