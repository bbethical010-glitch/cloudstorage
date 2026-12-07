const LEGACY_UPLOAD_PATH = /^\/api\/(upload_chunk|upload_complete|folder_manifest|folder_complete|upload\/archive(?:\/chunk)?)(?:$|\/)/;

/**
 * The relay forwards each v1 chunk through an authenticated streaming bridge.
 * Keep a request at or below the largest size proven on the physical relay path
 * so a multi-megabyte file is resumed as several independently acknowledged
 * chunks rather than one long-lived relay stream.
 */
export const RELAY_SAFE_UPLOAD_CHUNK_BYTES = 1024 * 1024;

export function isLegacyUploadPath(path: string): boolean {
  return LEGACY_UPLOAD_PATH.test(path) || (path.startsWith('/api/uploads/') && !path.startsWith('/api/uploads/v1/'));
}

export function assertVersionedUploadPath(path: string): void {
  if (isLegacyUploadPath(path)) throw new Error('UPLOAD_CONTRACT_V1_REQUIRED');
}
