import { describe, expect, it } from 'vitest';
import { verifyNodeRequest } from '../src/api/nodeAuth';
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
