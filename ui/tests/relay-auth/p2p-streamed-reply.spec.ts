import { expect, test } from '@playwright/test';

/**
 * A large API reply over the direct (WebRTC) link arrives the way WebRTCPeer streams it: `res-start`, data frames
 * (16-byte id, type 0, 8-byte offset, payload) on the files channel, then `download_complete` with the SHA-256 once
 * every byte is acknowledged. The browser used to ignore this, so folder listings of more than ~45 files showed on the
 * phone as "files — Interrupted" and the request waited for its timeout (device run 2026-12-22).
 */
type Outcome = { body?: string; status?: number; error?: string; sent: Array<Record<string, unknown>> };

async function stream(page: import('@playwright/test').Page, scenario: 'whole' | 'bad-hash' | 'too-big' | 'out-of-order'): Promise<Outcome> {
  await page.goto('/tests/relay-auth/fixture.html');
  return page.evaluate(async (scenario) => {
    const { P2PTransport } = await import('/src/app/hooks/p2pTransport.ts');
    const { uuidToBytes } = await import('/src/app/lib/p2p/uuidUtils.ts');
    const sent: Array<Record<string, unknown>> = [];
    const channel = (name: string) => Object.assign(new EventTarget(), {
      label: name, readyState: 'open', binaryType: 'arraybuffer', bufferedAmount: 0, bufferedAmountLowThreshold: 0,
      send(data: unknown) { if (typeof data === 'string') sent.push(JSON.parse(data)); },
      close() {},
    });
    const control = channel('control'); const files = channel('files');
    const transport = new P2PTransport();
    transport.attach(control as unknown as RTCDataChannel, files as unknown as RTCDataChannel);
    control.dispatchEvent(new Event('open'));
    const toPhone = (data: unknown) => control.dispatchEvent(new MessageEvent('message', { data: JSON.stringify(data) }));
    const frame = (id: string, offset: number, payload: Uint8Array) => {
      const buffer = new ArrayBuffer(25 + payload.byteLength); const bytes = new Uint8Array(buffer);
      bytes.set(uuidToBytes(id), 0); bytes[16] = 0; new DataView(buffer).setBigUint64(17, BigInt(offset), false);
      bytes.set(payload, 25);
      files.dispatchEvent(new MessageEvent('message', { data: buffer }));
    };
    const listing = JSON.stringify({ path: '/', files: Array.from({ length: 100 }, (_, i) => ({ name: `video-${i}.mov`, size: i })) });
    const body = new TextEncoder().encode(listing.padEnd(40_000, ' '));
    const reply = transport.fetch('/api/files?path=%2F');
    const request = sent.find(message => message.type === 'req')!;
    const id = request.id as string;
    toPhone({ type: 'res-start', id, status: 200, headers: { 'Content-Type': 'application/json' },
      size: scenario === 'too-big' ? 64 * 1024 * 1024 : body.byteLength });
    if (scenario !== 'too-big') {
      const pieces = [body.subarray(0, 16_348), body.subarray(16_348, 32_696), body.subarray(32_696)];
      const order = scenario === 'out-of-order' ? [0, 2, 1] : [0, 1, 2];
      let offsets = [0, 16_348, 32_696];
      for (const index of order) frame(id, offsets[index], pieces[index]);
      const digest = new Uint8Array(await crypto.subtle.digest('SHA-256', body));
      const sha256 = Array.from(digest, b => b.toString(16).padStart(2, '0')).join('');
      toPhone({ type: 'download_complete', transferId: id, sha256: scenario === 'bad-hash' ? '0'.repeat(64) : sha256 });
      offsets = [];
    }
    try {
      const response = await Promise.race([reply, new Promise<never>((_, reject) => setTimeout(() => reject(new Error('no answer within 2 s')), 2000))]);
      return { status: response.status, body: await response.text(), sent };
    } catch (error) {
      return { error: error instanceof Error ? error.message : String(error), sent };
    }
  }, scenario);
}

test('a large API reply streamed over the direct link is acknowledged, checked and delivered whole', async ({ page }) => {
  const result = await stream(page, 'whole');
  expect(result.error).toBeUndefined();
  expect(result.status).toBe(200);
  expect(JSON.parse(result.body!).files).toHaveLength(100);
  // Each piece is acknowledged with the running total, which is what the phone waits for before completing.
  expect(result.sent.filter(m => m.type === 'download_progress').map(m => m.offset)).toEqual([16_348, 32_696, 40_000]);
});

for (const [scenario, message] of [
  ['bad-hash', 'incomplete'],
  ['out-of-order', 'out of order'],
  ['too-big', 'too large'],
] as const) {
  test(`a streamed reply that is ${scenario.replace('-', ' ')} is refused, so the request falls back to the relay`, async ({ page }) => {
    const result = await stream(page, scenario);
    expect(result.body).toBeUndefined();
    expect(result.error).toContain(message);
    if (scenario !== 'bad-hash') {
      // The phone is told to stop sending.
      expect(result.sent.some(m => m.type === 'download_error' && m.error === 'REPLY_REJECTED')).toBe(true);
    }
  });
}
