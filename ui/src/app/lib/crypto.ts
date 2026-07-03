export let vaultKey: CryptoKey | null = null;

export function setVaultKey(key: CryptoKey | null) {
  vaultKey = key;
  if (key) {
    window.crypto.subtle.exportKey('raw', key).then(rawBuffer => {
      const b64 = bytesToBase64Url(new Uint8Array(rawBuffer));
      sessionStorage.setItem('vault_raw_key', b64);
    }).catch(() => {});
  } else {
    sessionStorage.removeItem('vault_raw_key');
  }
}

export async function getVaultKey(): Promise<CryptoKey | null> {
  if (vaultKey) return vaultKey;
  const storedB64 = sessionStorage.getItem('vault_raw_key');
  if (storedB64) {
    try {
      const rawBytes = base64UrlToBytes(storedB64);
      vaultKey = await window.crypto.subtle.importKey(
        'raw',
        rawBytes,
        { name: 'AES-GCM', length: 256 },
        true,
        ['encrypt', 'decrypt']
      );
      return vaultKey;
    } catch (e) {
      return null;
    }
  }
  return vaultKey;
}

export async function deriveKey(password: string): Promise<CryptoKey> {
  const enc = new TextEncoder();
  const keyMaterial = await window.crypto.subtle.importKey(
    'raw',
    enc.encode(password),
    { name: 'PBKDF2' },
    false,
    ['deriveBits', 'deriveKey']
  );

  const salt = enc.encode('SecureVault-Salt-1234');

  const derived = await window.crypto.subtle.deriveKey(
    {
      name: 'PBKDF2',
      salt: salt,
      iterations: 100000,
      hash: 'SHA-256'
    },
    keyMaterial,
    { name: 'AES-GCM', length: 256 },
    true,
    ['encrypt', 'decrypt']
  );
  setVaultKey(derived);
  return derived;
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

