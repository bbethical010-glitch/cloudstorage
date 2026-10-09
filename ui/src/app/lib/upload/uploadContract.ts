const LEGACY_UPLOAD_PATH = /^\/api\/(upload_chunk|upload_complete|folder_manifest|folder_complete|upload\/archive(?:\/chunk)?)(?:$|\/)/;

export function isLegacyUploadPath(path: string): boolean {
  return LEGACY_UPLOAD_PATH.test(path) || (path.startsWith('/api/uploads/') && !path.startsWith('/api/uploads/v1/'));
}

export function assertVersionedUploadPath(path: string): void {
  if (isLegacyUploadPath(path)) throw new Error('UPLOAD_CONTRACT_V1_REQUIRED');
}
