export let vaultKey: CryptoKey | null = null;

export const VAULT_FORMAT_VERSION = 1 as const;
export const VAULT_KDF_ALGORITHM = 'PBKDF2-HMAC-SHA-256' as const;
export const VAULT_KDF_ITERATIONS = 600_000;
export const VAULT_SALT_BYTES = 16;
export const VAULT_NONCE_BYTES = 12;
export const VAULT_TAG_BYTES = 16;
export const VAULT_ENVELOPE_HEADER_BYTES = 6;
export const VAULT_CHUNK_OVERHEAD = VAULT_ENVELOPE_HEADER_BYTES + VAULT_NONCE_BYTES + VAULT_TAG_BYTES;
export const VAULT_FILENAME_SUFFIX = '.vault1';
export const VAULT_MIN_PASSWORD_LENGTH = 12;
export const VAULT_MAX_PASSWORD_LENGTH = 1024;
export const VAULT_MAX_SINGLE_FILE_BYTES = 64 * 1024 * 1024;

const MAGIC = new Uint8Array([0x45, 0x53, 0x43, 0x56]); // ESCV
const VERIFIER_MARKER = new TextEncoder().encode('easy-storage-vault-verifier-v1');
const LEGACY_RAW_KEY = 'vault_raw_key';

const KIND_CHUNK = 1;
const KIND_FILENAME = 2;
const KIND_VERIFIER = 3;

export interface VaultKdfParams {
  version: 1;
  algorithm: typeof VAULT_KDF_ALGORITHM;
  iterations: number;
  salt: string;
}

export interface VaultMetadata {
  format: 'easy-storage-vault';
  version: 1;
  kdf: VaultKdfParams;
  verifier: string;
}

export interface CreatedVault {
  metadata: VaultMetadata;
  key: CryptoKey;
}

let vaultKeyId: string | null = null;

function clearLegacyRawKey(): void {
  try {
    sessionStorage.removeItem(LEGACY_RAW_KEY);
  } catch {
    // Storage is optional; the active key still remains memory-only.
  }
}

function invalid(code: string): Error {
  return new Error(code);
}

function validatePassword(password: string): void {
  if (typeof password !== 'string' || password.length < VAULT_MIN_PASSWORD_LENGTH || password.length > VAULT_MAX_PASSWORD_LENGTH) {
    throw invalid('VAULT_PASSWORD_INVALID');
  }
}

function decodeSalt(params: VaultKdfParams): Uint8Array {
  if (params.version !== VAULT_FORMAT_VERSION || params.algorithm !== VAULT_KDF_ALGORITHM ||
    !Number.isInteger(params.iterations) || params.iterations < VAULT_KDF_ITERATIONS || params.iterations > 1_500_000) {
    throw invalid('VAULT_KDF_INVALID');
  }
  const salt = base64UrlToBytes(params.salt);
  if (salt.length !== VAULT_SALT_BYTES) throw invalid('VAULT_KDF_INVALID');
  return salt;
}

function validateMetadata(value: unknown): asserts value is VaultMetadata {
  if (!value || typeof value !== 'object') throw invalid('VAULT_FORMAT_INVALID');
  const metadata = value as Partial<VaultMetadata>;
  if (metadata.format !== 'easy-storage-vault' || metadata.version !== VAULT_FORMAT_VERSION || typeof metadata.verifier !== 'string') {
    throw invalid('VAULT_FORMAT_INVALID');
  }
  if (!metadata.kdf || typeof metadata.kdf !== 'object') throw invalid('VAULT_FORMAT_INVALID');
  try {
    decodeSalt(metadata.kdf);
    const verifier = base64UrlToBytes(metadata.verifier);
    if (verifier.length < VAULT_CHUNK_OVERHEAD) throw invalid('VAULT_FORMAT_INVALID');
  } catch {
    throw invalid('VAULT_FORMAT_INVALID');
  }
}

function vaultIdentity(params: VaultKdfParams): string {
  // The salt identifies a vault for transformation/replay binding; it is not key material.
  return `vault-v${params.version}-${params.salt}`;
}

function randomBytes(length: number): Uint8Array {
  return globalThis.crypto.getRandomValues(new Uint8Array(length));
}

function bufferSource(bytes: Uint8Array): ArrayBuffer {
  const copy = new Uint8Array(bytes.length);
  copy.set(bytes);
  return copy.buffer;
}

async function deriveVaultKey(password: string, params: VaultKdfParams): Promise<CryptoKey> {
  validatePassword(password);
  const salt = decodeSalt(params);
  const material = await globalThis.crypto.subtle.importKey(
    'raw',
    new TextEncoder().encode(password),
    { name: 'PBKDF2' },
    false,
    ['deriveKey'],
  );
  return globalThis.crypto.subtle.deriveKey(
    { name: 'PBKDF2', salt: bufferSource(salt), iterations: params.iterations, hash: 'SHA-256' },
    material,
    { name: 'AES-GCM', length: 256 },
    false,
    ['encrypt', 'decrypt'],
  );
}

function makeHeader(kind: number): Uint8Array {
  const header = new Uint8Array(VAULT_ENVELOPE_HEADER_BYTES);
  header.set(MAGIC, 0);
  header[4] = VAULT_FORMAT_VERSION;
  header[5] = kind;
  return header;
}

function equalBytes(left: Uint8Array, right: Uint8Array): boolean {
  if (left.length !== right.length) return false;
  let difference = 0;
  for (let index = 0; index < left.length; index += 1) difference |= left[index] ^ right[index];
  return difference === 0;
}

async function encryptEnvelope(key: CryptoKey, kind: number, data: Uint8Array): Promise<Uint8Array> {
  const header = makeHeader(kind);
  const nonce = randomBytes(VAULT_NONCE_BYTES);
  const ciphertext = new Uint8Array(await globalThis.crypto.subtle.encrypt(
    { name: 'AES-GCM', iv: bufferSource(nonce), additionalData: bufferSource(header) },
    key,
    bufferSource(data),
  ));
  const envelope = new Uint8Array(header.length + nonce.length + ciphertext.length);
  envelope.set(header, 0);
  envelope.set(nonce, header.length);
  envelope.set(ciphertext, header.length + nonce.length);
  return envelope;
}

async function decryptEnvelope(key: CryptoKey, data: Uint8Array, expectedKind: number): Promise<Uint8Array> {
  if (data.length < VAULT_CHUNK_OVERHEAD) throw invalid('VAULT_ENVELOPE_INVALID');
  const header = data.slice(0, VAULT_ENVELOPE_HEADER_BYTES);
  const expectedHeader = makeHeader(expectedKind);
  if (!equalBytes(header, expectedHeader)) throw invalid('VAULT_ENVELOPE_INVALID');
  const nonce = data.slice(VAULT_ENVELOPE_HEADER_BYTES, VAULT_ENVELOPE_HEADER_BYTES + VAULT_NONCE_BYTES);
  const ciphertext = data.slice(VAULT_ENVELOPE_HEADER_BYTES + VAULT_NONCE_BYTES);
  try {
    return new Uint8Array(await globalThis.crypto.subtle.decrypt(
      { name: 'AES-GCM', iv: bufferSource(nonce), additionalData: bufferSource(header) },
      key,
      bufferSource(ciphertext),
    ));
  } catch {
    throw invalid('VAULT_TAMPERED');
  }
}

/** Derive a non-extractable AES-256-GCM key from a versioned vault KDF record. */
export async function deriveKey(password: string, params?: VaultKdfParams): Promise<CryptoKey> {
  if (!params) throw invalid('VAULT_KDF_PARAMS_REQUIRED');
  return deriveVaultKey(password, params);
}

/** Create metadata and activate the newly created vault only in module memory. */
export async function createVaultMetadata(password: string): Promise<CreatedVault> {
  validatePassword(password);
  const params: VaultKdfParams = {
    version: VAULT_FORMAT_VERSION,
    algorithm: VAULT_KDF_ALGORITHM,
    iterations: VAULT_KDF_ITERATIONS,
    salt: bytesToBase64Url(randomBytes(VAULT_SALT_BYTES)),
  };
  const key = await deriveVaultKey(password, params);
  const verifier = await encryptEnvelope(key, KIND_VERIFIER, VERIFIER_MARKER);
  const metadata: VaultMetadata = {
    format: 'easy-storage-vault',
    version: VAULT_FORMAT_VERSION,
    kdf: params,
    verifier: bytesToBase64Url(verifier),
  };
  setActiveKey(key, vaultIdentity(params));
  return { metadata, key };
}

/** Verify metadata and passkey before activating the non-extractable key. */
export async function unlockVault(password: string, metadata: VaultMetadata): Promise<CryptoKey> {
  validateMetadata(metadata);
  try {
    const key = await deriveVaultKey(password, metadata.kdf);
    const marker = await decryptEnvelope(key, base64UrlToBytes(metadata.verifier), KIND_VERIFIER);
    if (!equalBytes(marker, VERIFIER_MARKER)) throw invalid('VAULT_UNLOCK_FAILED');
    setActiveKey(key, vaultIdentity(metadata.kdf));
    return key;
  } catch (error) {
    lockVault();
    if (error instanceof Error && error.message === 'VAULT_FORMAT_INVALID') throw error;
    throw invalid('VAULT_UNLOCK_FAILED');
  }
}

function setActiveKey(key: CryptoKey, identity: string): void {
  vaultKey = key;
  vaultKeyId = identity;
  clearLegacyRawKey();
}

/** Compatibility setter: it never persists or exports the supplied key. */
export function setVaultKey(key: CryptoKey | null): void {
  if (!key) {
    lockVault();
    return;
  }
  setActiveKey(key, 'vault-v1-external');
}

/** Explicitly clear the active key and any raw-key residue from older builds. */
export function lockVault(): void {
  vaultKey = null;
  vaultKeyId = null;
  clearLegacyRawKey();
}

export async function getVaultKey(): Promise<CryptoKey | null> {
  clearLegacyRawKey();
  return vaultKey;
}

/** Non-secret identity for resumable transformation binding; never export key bytes. */
export function getVaultKeyId(): string | null {
  return vaultKeyId;
}

export async function encryptChunk(key: CryptoKey, data: Uint8Array): Promise<Uint8Array> {
  return encryptEnvelope(key, KIND_CHUNK, data);
}

export async function decryptChunk(key: CryptoKey, data: Uint8Array): Promise<Uint8Array> {
  return decryptEnvelope(key, data, KIND_CHUNK);
}

/** Bounded v1 file container used by the current browser/native storage path. */
export async function encryptVaultFile(key: CryptoKey, file: Blob): Promise<Blob> {
  if (file.size > VAULT_MAX_SINGLE_FILE_BYTES) throw invalid('VAULT_FILE_TOO_LARGE');
  const encrypted = await encryptChunk(key, new Uint8Array(await file.arrayBuffer()));
  return new Blob([bufferSource(encrypted)], { type: 'application/octet-stream' });
}

export async function decryptVaultFile(key: CryptoKey, file: Blob): Promise<Blob> {
  if (file.size < VAULT_CHUNK_OVERHEAD || file.size > VAULT_MAX_SINGLE_FILE_BYTES + VAULT_CHUNK_OVERHEAD) {
    throw invalid('VAULT_FILE_INVALID');
  }
  const decrypted = await decryptChunk(key, new Uint8Array(await file.arrayBuffer()));
  return new Blob([bufferSource(decrypted)], { type: 'application/octet-stream' });
}

export function bytesToBase64Url(bytes: Uint8Array): string {
  let binary = '';
  for (let i = 0; i < bytes.byteLength; i += 1) binary += String.fromCharCode(bytes[i]);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function base64UrlToBytes(value: string): Uint8Array {
  if (!/^[A-Za-z0-9_-]+$/.test(value) || value.length % 4 === 1) throw invalid('VAULT_BASE64_INVALID');
  let base64 = value.replace(/-/g, '+').replace(/_/g, '/');
  while (base64.length % 4) base64 += '=';
  let binary: string;
  try {
    binary = atob(base64);
  } catch {
    throw invalid('VAULT_BASE64_INVALID');
  }
  const bytes = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i += 1) bytes[i] = binary.charCodeAt(i);
  return bytes;
}

function validateFilename(filename: string): void {
  if (!filename || filename === '.' || filename === '..' || /[\\/\u0000-\u001f\u007f]/.test(filename)) {
    throw invalid('VAULT_FILENAME_INVALID');
  }
}

export async function encryptFilename(key: CryptoKey, filename: string): Promise<string> {
  validateFilename(filename);
  const encrypted = await encryptEnvelope(key, KIND_FILENAME, new TextEncoder().encode(filename));
  return bytesToBase64Url(encrypted) + VAULT_FILENAME_SUFFIX;
}

export async function decryptFilename(key: CryptoKey, encryptedFilename: string): Promise<string> {
  if (!encryptedFilename.endsWith(VAULT_FILENAME_SUFFIX)) throw invalid('VAULT_FILENAME_FORMAT_UNSUPPORTED');
  const base64 = encryptedFilename.slice(0, -VAULT_FILENAME_SUFFIX.length);
  try {
    const decrypted = await decryptEnvelope(key, base64UrlToBytes(base64), KIND_FILENAME);
    const filename = new TextDecoder('utf-8', { fatal: true }).decode(decrypted);
    validateFilename(filename);
    return filename;
  } catch {
    throw invalid('VAULT_FILENAME_INVALID');
  }
}

if (typeof window !== 'undefined') {
  window.addEventListener('pagehide', lockVault);
}
