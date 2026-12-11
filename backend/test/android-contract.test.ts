import { describe, expect, it } from 'vitest';
import { verifyNodeRequest, verifyRelayRequest } from '../src/api/nodeAuth';
import { sha256Hex } from '../src/shared/crypto';

/**
 * The same fixed vector as app/src/test/.../ControlPlaneTest.kt (ControlCheckinProtocolTest).
 * Signed with an openssl P-256 key in DER form, exactly what Android's SHA256withECDSA produces.
 */
const VECTOR = {
  publicKey: 'MFkwEwYHKoZIzj0CAQYIKoZIzj0DAQcDQgAEUQmkF2im4qwmHAkKSnkTPsX9F7oBBOH8_2_jckgqJ2hsQ3-NimxlrCyhNPErkzknmgTZmi6utL2gaFymsp2v_A',
  nodeId: '35EAED7DEA69F3B068BF61C41F5C6827040220B9B5F65BAEFAFB49F1EE75D1FD',
  body: '{"appVersionName":"1.18","appVersionCode":18,"androidSdk":35,"notificationsEnabled":true}',
  bodySha256: '9890fe56a21de47b026f2d0947fda35207c0a75fc1f5ab0f3587f722292456ce',
  timestamp: 1_797_000_000_000,
  nonce: 'contract-vector-nonce-01',
  signature: 'MEUCIE7WfjUi95iaqIrTgcSswFqGAawbe0hGNWIW6cCDE8k1AiEA5aWCAic4QA6dw3yskxVw0ik5ILFm5b13aaLJFWXmhoo',
};

function headers(overrides: Partial<Record<string, string>> = {}) {
  return new Headers({
    'X-Node-Id': VECTOR.nodeId,
    'X-Node-Public-Key': VECTOR.publicKey,
    'X-Node-Timestamp': String(VECTOR.timestamp),
    'X-Node-Nonce': VECTOR.nonce,
    'X-Node-Signature': VECTOR.signature,
    ...overrides,
  });
}

describe('Android check-in contract', () => {
  it('hashes the body the same way as the app', async () => {
    expect(await sha256Hex(VECTOR.body)).toBe(VECTOR.bodySha256);
  });

  it('accepts the signature the app produces', async () => {
    const result = await verifyNodeRequest(headers(), VECTOR.body, VECTOR.timestamp + 1_000);
    expect(result).toMatchObject({ ok: true, nodeId: VECTOR.nodeId });
  });

  it('rejects the same signature if any signed field changes', async () => {
    expect((await verifyNodeRequest(headers(), VECTOR.body.replace('18,', '19,'), VECTOR.timestamp)).ok).toBe(false);
    expect((await verifyNodeRequest(headers({ 'X-Node-Nonce': 'contract-vector-nonce-02' }), VECTOR.body, VECTOR.timestamp)).ok).toBe(false);
    expect((await verifyNodeRequest(headers({ 'X-Node-Timestamp': String(VECTOR.timestamp + 1) }), VECTOR.body, VECTOR.timestamp)).ok).toBe(false);
  });
});

describe('relay HMAC contract', () => {
  // Same vectors as relay/src/test/.../ControlPlaneLinkTest.kt, computed independently with openssl.
  const secret = 'test-relay-secret-0123456789abcdef0123';
  const body = `{"events":[{"nodeId":"${VECTOR.nodeId}","type":"online","at":1797000000000}]}`;
  const relayHeaders = (nonce: string, signature: string) =>
    new Headers({ 'X-Relay-Timestamp': '1797000000000', 'X-Relay-Nonce': nonce, 'X-Relay-Signature': signature });

  it('accepts the relay event signature', async () => {
    const result = await verifyRelayRequest(
      secret,
      'POST',
      '/v1/relay/events',
      relayHeaders('contract-relay-nonce-01', '6376c86d43d20f7ae5e9b0b8149dc5d7b79fe377f264398d1b3f7e467cc44d7f'),
      body,
      1_797_000_000_000,
    );
    expect(result.ok).toBe(true);
  });

  it('accepts the relay blocklist signature', async () => {
    const result = await verifyRelayRequest(
      secret,
      'GET',
      '/v1/relay/blocklist',
      relayHeaders('contract-relay-nonce-02', '73b33fb3e5ab37797587942e64ce46aff5a224cdbafef695bb69dc9ea1c42e77'),
      '',
      1_797_000_000_000,
    );
    expect(result.ok).toBe(true);
  });
});
