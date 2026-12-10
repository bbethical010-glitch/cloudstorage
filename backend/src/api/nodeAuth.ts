import { base64UrlToBytes, derToRawEcdsa, sha256Hex, timingSafeEqual, hmacSha256Hex } from '../shared/crypto';

/** Requests older or newer than this are refused, and nonces are remembered at least this long. */
export const CLOCK_SKEW_MS = 5 * 60 * 1000;

/**
 * Canonical text a phone signs for a check-in, with its Keystore key (SHA256withECDSA).
 * The node ID is the upper-case hex SHA-256 of the SPKI public key, the same identity the relay uses,
 * so the backend can check the key belongs to the node without trusting first use.
 */
export function nodeCanonical(nodeId: string, timestamp: string, nonce: string, bodySha256: string): string {
  return ['control-checkin-v1', `nodeId=${nodeId}`, `timestamp=${timestamp}`, `nonce=${nonce}`, `bodySha256=${bodySha256}`].join('\n');
}

export type NodeAuthResult = { ok: true; nodeId: string; publicKey: string; nonce: string } | { ok: false; error: string };

export async function verifyNodeRequest(
  headers: Headers,
  body: string,
  now = Date.now(),
): Promise<NodeAuthResult> {
  const nodeId = headers.get('X-Node-Id') ?? '';
  const publicKey = headers.get('X-Node-Public-Key') ?? '';
  const timestamp = headers.get('X-Node-Timestamp') ?? '';
  const nonce = headers.get('X-Node-Nonce') ?? '';
  const signature = headers.get('X-Node-Signature') ?? '';

  if (!/^[A-F0-9]{64}$/.test(nodeId)) return { ok: false, error: 'invalid_node_id' };
  if (!/^[A-Za-z0-9_-]{60,600}$/.test(publicKey)) return { ok: false, error: 'invalid_public_key' };
  if (!/^\d{13}$/.test(timestamp) || Math.abs(now - Number(timestamp)) > CLOCK_SKEW_MS) return { ok: false, error: 'stale_request' };
  if (!/^[A-Za-z0-9_-]{16,64}$/.test(nonce)) return { ok: false, error: 'invalid_nonce' };
  if (!/^[A-Za-z0-9_-]{40,200}$/.test(signature)) return { ok: false, error: 'invalid_signature' };

  try {
    const spki = base64UrlToBytes(publicKey);
    if ((await sha256Hex(spki)).toUpperCase() !== nodeId) return { ok: false, error: 'key_mismatch' };
    const key = await crypto.subtle.importKey('spki', spki, { name: 'ECDSA', namedCurve: 'P-256' }, false, ['verify']);
    const canonical = nodeCanonical(nodeId, timestamp, nonce, await sha256Hex(body));
    const valid = await crypto.subtle.verify(
      { name: 'ECDSA', hash: 'SHA-256' },
      key,
      derToRawEcdsa(base64UrlToBytes(signature)),
      new TextEncoder().encode(canonical),
    );
    if (!valid) return { ok: false, error: 'bad_signature' };
  } catch {
    return { ok: false, error: 'bad_signature' };
  }
  return { ok: true, nodeId, publicKey, nonce };
}

/** Relay → API: hex HMAC-SHA256 over "relay-v1\n<method>\n<path>\n<timestamp>\n<nonce>\n<body>". */
export function relayCanonical(method: string, path: string, timestamp: string, nonce: string, body: string): string {
  return ['relay-v1', method.toUpperCase(), path, timestamp, nonce, body].join('\n');
}

export async function verifyRelayRequest(
  secret: string | undefined,
  method: string,
  path: string,
  headers: Headers,
  body: string,
  now = Date.now(),
): Promise<{ ok: true; nonce: string } | { ok: false; error: string; status: 401 | 503 }> {
  if (!secret || secret.length < 32) return { ok: false, error: 'relay_ingest_not_configured', status: 503 };
  const timestamp = headers.get('X-Relay-Timestamp') ?? '';
  const nonce = headers.get('X-Relay-Nonce') ?? '';
  const signature = (headers.get('X-Relay-Signature') ?? '').toLowerCase();
  if (!/^\d{13}$/.test(timestamp) || Math.abs(now - Number(timestamp)) > CLOCK_SKEW_MS) return { ok: false, error: 'stale_request', status: 401 };
  if (!/^[A-Za-z0-9_-]{16,64}$/.test(nonce)) return { ok: false, error: 'invalid_nonce', status: 401 };
  const expected = await hmacSha256Hex(secret, relayCanonical(method, path, timestamp, nonce, body));
  if (!timingSafeEqual(expected, signature)) return { ok: false, error: 'bad_signature', status: 401 };
  return { ok: true, nonce };
}
