import { expect, test, type Page } from '@playwright/test';
import type * as PhoneModule from './direct-phone';

/** Uploads over the direct link: their bytes must not touch the relay, and nobody may notice when the link breaks (DIRECT_FIRST.md). */
declare global { interface Window { phones: typeof PhoneModule } }

async function open(page: Page) {
  await page.goto('/tests/relay-auth/fixture.html');
  await page.evaluate(async () => { const module = '/tests/relay-auth/direct-phone.ts'; window.phones = await import(/* @vite-ignore */ module); });
}
const MB = 1024 * 1024;

test('a file is sent over the direct link; only its beginning and end use the relay', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    const ends = await phone.send([new File([fileOf(12 * MB + 17) as Uint8Array<ArrayBuffer>], 'film.bin')]);
    return { ends, log: [...phone.uploadLog].sort(), mode: phone.controller.mode, greetings: phone.greetings };
  }, MB);
  expect(result.ends).toEqual(['sent']);
  expect(result.log).toEqual(['direct 0', 'direct 1', 'direct 2', 'relay complete', 'relay context', 'relay init']);
  expect(result.mode).toBe('p2p');
  // A piece size in the greeting would change how the app sends downloads.
  expect(result.greetings).toEqual([{ type: 'handshake', answer: true }]);
});

test('several small files and an empty one all go directly', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async () => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    const ends = await phone.send([0, 1, 300, 70_000, 200_000].map((size, n) => new File([fileOf(size, n + 1) as Uint8Array<ArrayBuffer>], `${n}.bin`)));
    return { ends, direct: phone.uploadLog.filter(one => one.startsWith('direct')).length, relay: phone.uploadLog.filter(one => /^relay \d/.test(one)) };
  });
  expect(result).toEqual({ ends: Array(5).fill('sent'), direct: 5, relay: [] });
});

test('when the link breaks in the middle of a part, the relay takes the same part and the file arrives whole', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    phone.onPartPiece = (index, bytes) => { if (index === 1 && bytes > MB) phone.hangUp(); };
    // The cloud loses the relay for a moment together with the link.
    const troubles = [{ status: 0, body: null }, { status: 404, body: { error: 'NODE_NOT_FOUND' } }, { status: 502, body: { error: 'NODE_UNREACHABLE' } }];
    phone.partAnswer = (_index, way) => way === 'relay' ? troubles.shift() : undefined;
    const ends = await phone.send([new File([fileOf(22 * MB) as Uint8Array<ArrayBuffer>], 'film.bin')]);
    return { ends, troubles: troubles.length, last: phone.uploadLog.at(-1) };
  }, MB);
  expect(result).toEqual({ ends: ['sent'], troubles: 0, last: 'relay complete' });
});

test('a link that went dead without a word costs one short wait, and is used again once it answers', async ({ page }) => {
  test.setTimeout(60_000);
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    phone.onPartPiece = index => { if (index === 1) phone.deaf = true; };
    const started = performance.now();
    const first = await phone.send([new File([fileOf(32 * MB) as Uint8Array<ArrayBuffer>], 'a.bin')]);
    const took = performance.now() - started;
    const relayed = phone.uploadLog.filter(one => /^relay \d/.test(one)).length;
    phone.onPartPiece = () => {}; phone.deaf = false;
    phone.transport.dataChannel!.send(JSON.stringify({ type: 'heartbeat', ts: 0 }));
    await new Promise(resolve => setTimeout(resolve, 300));
    phone.uploadLog = [];
    const second = await phone.send([new File([fileOf(300) as Uint8Array<ArrayBuffer>], 'b.bin')]);
    return { first, second, took, relayed, again: phone.uploadLog.includes('direct 0') };
  }, MB);
  expect(result).toMatchObject({ first: ['sent'], second: ['sent'], again: true });
  expect(result.relayed).toBeGreaterThanOrEqual(5);
  expect(result.took).toBeGreaterThan(7_000);
  expect(result.took).toBeLessThan(20_000);
});

test('a slow drive is waited for as long as the device still answers', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async () => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    const put = phone['takePart'].bind(phone);
    (phone as any).takePart = async (...given: Parameters<typeof put>) => { await new Promise(resolve => setTimeout(resolve, 11_000)); return put(...given); };
    const ends = await phone.send([new File([fileOf(300) as Uint8Array<ArrayBuffer>], 'slow.bin')]);
    return { ends, parts: phone.uploadLog.filter(one => /\d$/.test(one)) };
  });
  expect(result).toEqual({ ends: ['sent'], parts: ['direct 0'] });
});

test('what the device refuses is not sent once more over the relay', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async () => {
    const { DirectPhone, fileOf } = window.phones;
    const out = [];
    for (const [status, error] of [[409, 'UPLOAD_STOPPED'], [403, 'UPLOAD_AUTHORITY_CHANGED'], [503, 'UPLOAD_STORAGE_UNAVAILABLE'], [400, 'PART_REFUSED']] as const) {
      const phone = new DirectPhone({ files: {} });
      await phone.connect();
      phone.partAnswer = (_index, way) => way === 'direct' ? { status, body: { error } } : undefined;
      const [end] = await phone.send([new File([fileOf(300) as Uint8Array<ArrayBuffer>], 'a.bin')]);
      out.push({ end, relayed: phone.uploadLog.includes('relay 0') });
      phone.hangUp();
    }
    return out;
  });
  expect(result.map(one => one.relayed)).toEqual([false, false, false, true]); // The last is the link's own word, not the cloud's.
  expect(result[0].end).toContain('stopped on the device');
  expect(result[1].end).toContain('permission');
  expect(result[2].end).toContain('could not be written');
  expect(result[3].end).toBe('sent');
});

test('cancel in the middle of a part drops it on the device, and nothing goes over the relay', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    const cancel = new AbortController();
    phone.onPartPiece = (_index, bytes) => { if (bytes > MB) cancel.abort(new DOMException('Transfer cancelled by the user.', 'AbortError')); };
    const ends = await phone.send([new File([fileOf(30 * MB) as Uint8Array<ArrayBuffer>], 'film.bin')], cancel.signal);
    await new Promise(resolve => setTimeout(resolve, 500));
    return { ends, relayed: phone.uploadLog.filter(one => /^relay \d/.test(one)).length, dropped: phone.uploadLog.filter(one => one.startsWith('dropped')).length,
      waiting: phone.arriving.size, cancelled: [...phone.uploads.values()].every(upload => upload.cancelled) };
  }, MB);
  expect(result).toMatchObject({ ends: ['You cancelled this upload. Nothing was saved.'], relayed: 0, waiting: 0, cancelled: true });
  expect(result.dropped).toBeGreaterThan(0);
});

test('files sent while the link is being set up wait for it once, not one after the other', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async () => {
    const { DirectPhone, fileOf } = window.phones;
    const files = () => [1, 2, 3, 4, 5, 6].map(n => new File([fileOf(300, n) as Uint8Array<ArrayBuffer>], `${n}.bin`));
    const phone = new DirectPhone({ files: {} });
    phone.connecting = true;
    const early = phone.send(files());
    await new Promise(resolve => setTimeout(resolve, 500));
    await phone.connect(); phone.connecting = false;
    const first = await early;
    const relayed = phone.uploadLog.filter(one => /^relay \d/.test(one)).length;
    phone.hangUp(); phone.connecting = true; // Never gets there.
    const started = performance.now();
    const second = await phone.send(files());
    return { first, second, relayed, waited: performance.now() - started };
  });
  expect(result).toMatchObject({ first: Array(6).fill('sent'), second: Array(6).fill('sent'), relayed: 0 });
  expect(result.waited).toBeGreaterThan(3_000);
  expect(result.waited).toBeLessThan(7_000);
});

test('an older app gets small files over the relay; a large one is refused before it is read', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {}, old: true });
    await phone.connect();
    let read = 0;
    const large = () => { const file = new File([new Uint8Array(1)], 'large.bin'); Object.defineProperty(file, 'size', { value: 65 * MB }); file.slice = () => { read++; return new Blob(); }; return file; };
    const small = await phone.send([new File([fileOf(300) as Uint8Array<ArrayBuffer>], 'a.bin')]);
    const older = await phone.send([large()]);
    phone.hangUp();
    const without = await phone.send([large()]);
    return { small, parts: phone.uploadLog.filter(one => /\d$/.test(one)), older, without, read };
  }, MB);
  expect(result).toEqual({ small: ['sent'], parts: ['relay 0'], read: 0,
    older: ['refused: Update Enablit on the phone or computer your cloud runs on to send files larger than 64 MB. Nothing was sent.'],
    without: ["refused: Files larger than 64 MB need a direct connection to your cloud, and there isn't one right now. Nothing was sent."] });
});

test('a large file that began directly may end over the relay', async ({ page }) => {
  test.setTimeout(60_000);
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    phone.onPartPiece = index => { if (index === 6) phone.hangUp(); };
    const ends = await phone.send([new File([fileOf(66 * MB) as Uint8Array<ArrayBuffer>], 'film.bin')]);
    return { ends, direct: phone.uploadLog.filter(one => one.startsWith('direct')).length, relay: phone.uploadLog.filter(one => /^relay \d/.test(one)).length };
  }, MB);
  expect(result.ends).toEqual(['sent']);
  expect(result.direct).toBeGreaterThanOrEqual(4);
  expect(result.relay).toBeGreaterThanOrEqual(7);
});

test('one break with several files on their way is one loss: the next file goes directly again at once', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    let broken = false; let pieces = 0;
    // All three are on the link, and none has arrived, when it breaks.
    phone.onPartPiece = () => { if (phone.arriving.size === 3 && !broken && ++pieces > 3) { broken = true; phone.hangUp(); } };
    const files = [1, 2, 3].map(n => new File([fileOf(3 * MB, n) as Uint8Array<ArrayBuffer>], `${n}.bin`));
    const first = await phone.send(files);
    const relayed = phone.uploadLog.filter(one => /^relay \d/.test(one)).length;
    await phone.connect();
    await new Promise(resolve => setTimeout(resolve, 200));
    phone.uploadLog = [];
    const second = await phone.send([new File([fileOf(300) as Uint8Array<ArrayBuffer>], 'next.bin')]);
    return { first, second, relayed, parts: phone.uploadLog.filter(one => /\d$/.test(one)) };
  }, MB);
  expect(result).toEqual({ first: Array(3).fill('sent'), second: ['sent'], relayed: 3, parts: ['direct 0'] });
});

test('a large file waits for a link that was just lost, instead of being refused', async ({ page }) => {
  test.setTimeout(90_000);
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: {} });
    await phone.connect();
    const film = (n: number) => new File([fileOf(65 * MB, n) as Uint8Array<ArrayBuffer>], `${n}.bin`);
    let back: Promise<void> | undefined;
    // The link goes as the first one ends, and nobody is making a new one for two seconds.
    const relay = phone['relayUpload'].bind(phone);
    (phone as any).relayUpload = (url: URL, init?: RequestInit) => {
      if (url.pathname.endsWith('/complete') && !back) { phone.hangUp(); back = new Promise(resolve => setTimeout(resolve, 2_000)).then(() => phone.connect()); }
      return relay(url, init);
    };
    const together = await phone.send([film(1), film(2)]);
    await back;
    phone.hangUp();
    const later = phone.send([film(3)]); // Chosen during the gap.
    await new Promise(resolve => setTimeout(resolve, 2_000));
    await phone.connect();
    return { together, later: await later, relayed: phone.uploadLog.filter(one => /^relay \d/.test(one)).length };
  }, MB);
  expect(result).toEqual({ together: ['sent', 'sent'], later: ['sent'], relayed: 0 });
});
