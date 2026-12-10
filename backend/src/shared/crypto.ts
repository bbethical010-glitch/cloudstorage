const encoder = new TextEncoder();

export function bytesToHex(bytes: ArrayBuffer | Uint8Array): string {
  const view = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let out = '';
  for (const b of view) out += b.toString(16).padStart(2, '0');
  return out;
}

export function bytesToBase64Url(bytes: ArrayBuffer | Uint8Array): string {
  const view = bytes instanceof Uint8Array ? bytes : new Uint8Array(bytes);
  let binary = '';
  for (const b of view) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
}

export function base64UrlToBytes(value: string): Uint8Array {
  if (!/^[A-Za-z0-9_-]*$/.test(value)) throw new Error('invalid base64url');
  const padded = value.replace(/-/g, '+').replace(/_/g, '/') + '='.repeat((4 - (value.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

export async function sha256Hex(data: string | Uint8Array): Promise<string> {
  const bytes = typeof data === 'string' ? encoder.encode(data) : data;
  return bytesToHex(await crypto.subtle.digest('SHA-256', bytes));
}

export function randomToken(byteLength = 32): string {
  const bytes = new Uint8Array(byteLength);
  crypto.getRandomValues(bytes);
  return bytesToBase64Url(bytes);
}

/** Constant-time comparison of two strings (length leak only). */
export function timingSafeEqual(a: string, b: string): boolean {
  const ab = encoder.encode(a);
  const bb = encoder.encode(b);
  if (ab.length !== bb.length) return false;
  let diff = 0;
  for (let i = 0; i < ab.length; i++) diff |= ab[i] ^ bb[i];
  return diff === 0;
}

export async function hmacSha256Hex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey('raw', encoder.encode(secret), { name: 'HMAC', hash: 'SHA-256' }, false, [
    'sign',
  ]);
  return bytesToHex(await crypto.subtle.sign('HMAC', key, encoder.encode(message)));
}

/** Salted, truncated IP hash. Raw IP addresses are never stored. */
export async function hashIp(ip: string | null | undefined, salt: string | undefined): Promise<string | null> {
  if (!ip) return null;
  return (await sha256Hex(`${salt ?? ''}|ip|${ip}`)).slice(0, 24);
}

/**
 * Converts an ASN.1 DER ECDSA signature (what Java's SHA256withECDSA produces) into the raw
 * r||s form Web Crypto expects. P-256 → 64 bytes.
 */
export function derToRawEcdsa(der: Uint8Array, size = 32): Uint8Array {
  let offset = 0;
  const expect = (byte: number) => {
    if (der[offset++] !== byte) throw new Error('invalid DER signature');
  };
  const readLength = (): number => {
    let len = der[offset++];
    if (len & 0x80) {
      const count = len & 0x7f;
      if (count < 1 || count > 2) throw new Error('invalid DER length');
      len = 0;
      for (let i = 0; i < count; i++) len = (len << 8) | der[offset++];
    }
    return len;
  };
  expect(0x30);
  const seqLen = readLength();
  if (offset + seqLen !== der.length) throw new Error('invalid DER sequence');
  const readInt = (): Uint8Array => {
    expect(0x02);
    const len = readLength();
    if (len < 1 || offset + len > der.length) throw new Error('invalid DER integer');
    let value = der.slice(offset, offset + len);
    offset += len;
    while (value.length > 1 && value[0] === 0) value = value.slice(1);
    if (value.length > size) throw new Error('DER integer too large');
    const padded = new Uint8Array(size);
    padded.set(value, size - value.length);
    return padded;
  };
  const r = readInt();
  const s = readInt();
  if (offset !== der.length) throw new Error('trailing DER bytes');
  const raw = new Uint8Array(size * 2);
  raw.set(r, 0);
  raw.set(s, size);
  return raw;
}
