export let vaultKey: CryptoKey | null = null;

/**
 * Secure Vault is intentionally unavailable until S14 defines the encrypted
 * format, key lifecycle, recovery semantics and verified storage contract.
 * Keep this boundary explicit so stale keys from older builds cannot silently
 * re-enable plaintext or partially encrypted vault operations.
 */
export function setVaultKey(_key: CryptoKey | null) {
  vaultKey = null;
  try { sessionStorage.removeItem('vault_raw_key'); } catch { /* storage unavailable */ }
}

export async function getVaultKey(): Promise<CryptoKey | null> {
  vaultKey = null;
  try { sessionStorage.removeItem('vault_raw_key'); } catch { /* storage unavailable */ }
  return null;
}

export async function deriveKey(_password: string): Promise<CryptoKey> {
  throw new Error('VAULT_UNAVAILABLE');
}

export async function encryptChunk(key: CryptoKey, data: Uint8Array): Promise<Uint8Array> {
  const iv = window.crypto.getRandomValues(new Uint8Array(12));
  const encrypted = await window.crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: iv },
    key,
    data
  );
  
  const encryptedChunk = new Uint8Array(iv.length + encrypted.byteLength);
  encryptedChunk.set(iv, 0);
  encryptedChunk.set(new Uint8Array(encrypted), iv.length);
  return encryptedChunk;
}

export async function decryptChunk(key: CryptoKey, data: Uint8Array): Promise<Uint8Array> {
  if (data.length < 12) {
    throw new Error('Invalid encrypted chunk: too short');
  }
  
  const iv = data.slice(0, 12);
  const encryptedPayload = data.slice(12);
  
  const decrypted = await window.crypto.subtle.decrypt(
    { name: 'AES-GCM', iv: iv },
    key,
    encryptedPayload
  );
  
  return new Uint8Array(decrypted);
}

export function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.byteLength; i++) {
    binary += String.fromCharCode(bytes[i]);
  }
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function base64UrlToBytes(base64: string): Uint8Array {
  base64 = base64.replace(/-/g, '+').replace(/_/g, '/');
  while (base64.length % 4) {
    base64 += '=';
  }
  const binary = atob(base64);
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) {
    bytes[i] = binary.charCodeAt(i);
  }
  return bytes;
}

export async function encryptFilename(key: CryptoKey, filename: string): Promise<string> {
  const enc = new TextEncoder();
  const encrypted = await encryptChunk(key, enc.encode(filename));
  return bytesToBase64Url(encrypted) + '.vault';
}

export async function decryptFilename(key: CryptoKey, encryptedFilename: string): Promise<string> {
  if (!encryptedFilename.endsWith('.vault')) return encryptedFilename;
  const base64 = encryptedFilename.slice(0, -6);
  const encrypted = base64UrlToBytes(base64);
  const decrypted = await decryptChunk(key, encrypted);
  const dec = new TextDecoder();
  return dec.decode(decrypted);
}
