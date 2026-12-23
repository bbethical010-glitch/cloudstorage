import { VAULT_MAX_SINGLE_FILE_BYTES, encryptFilename, encryptVaultFile } from '../../app/lib/crypto';

/** SAF/most providers cap a single name at 255 UTF-8 bytes; an encrypted name must fit. */
export const VAULT_MAX_STORED_NAME_BYTES = 255;

export interface PreparedVaultUpload {
  /** Encrypted v1 container (`.vault1` name) that is actually sent to the phone. */
  upload: File;
  /** Plaintext name, shown only in this browser's transfer list. */
  displayName: string;
}

/**
 * S14: encrypt files for a SecureVault upload with the existing v1 format (crypto.ts is unchanged).
 * Content becomes one authenticated container (<= 64 MiB plaintext) and the name a fresh random
 * `.vault1` envelope. Nothing is uploaded unless every selected file can be prepared.
 */
export async function prepareVaultUpload(files: readonly File[], key: CryptoKey): Promise<PreparedVaultUpload[]> {
  for (const file of files) {
    if (file.size > VAULT_MAX_SINGLE_FILE_BYTES) {
      throw new Error(`"${file.name}" is larger than the 64 MiB encrypted-vault limit. Nothing was uploaded.`);
    }
  }
  const prepared: PreparedVaultUpload[] = [];
  for (const file of files) {
    const storedName = await encryptFilename(key, file.name);
    if (new TextEncoder().encode(storedName).byteLength > VAULT_MAX_STORED_NAME_BYTES) {
      throw new Error(`"${file.name}" has a name too long to encrypt within your drive's 255-byte limit. Shorten it and try again. Nothing was uploaded.`);
    }
    const encrypted = await encryptVaultFile(key, file);
    prepared.push({ upload: new File([encrypted], storedName, { type: 'application/octet-stream' }), displayName: file.name });
  }
  return prepared;
}

/** Plain-language message for the crypto/storage layer's VAULT_UNAVAILABLE code. */
export function vaultActionError(error: unknown, action: string): Error {
  if (error instanceof Error && error.message === 'VAULT_UNAVAILABLE') {
    return new Error(`Unlock the encrypted vault in Settings before you ${action}. Nothing was changed.`);
  }
  return error instanceof Error ? error : new Error(`Could not ${action}.`);
}
