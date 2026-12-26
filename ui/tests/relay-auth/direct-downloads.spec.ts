import { createHash } from 'node:crypto';
import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_FOLDER, UI_REPAIR_ZIP } from './ui-repair-contract';
import type * as PhoneModule from './direct-phone';

/** Downloads over the direct link, and what the person must never notice: a change of route halfway (DIRECT_FIRST.md). */
declare global { interface Window { phones: typeof PhoneModule } }

async function open(page: Page) {
  await page.goto('/tests/relay-auth/fixture.html');
  await page.evaluate(async () => { const module = '/tests/relay-auth/direct-phone.ts'; window.phones = await import(/* @vite-ignore */ module); });
}
const MB = 1024 * 1024;

test('a file comes over the direct link alone, whole, and no more is sent than is read', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const file = fileOf(6 * MB);
    const phone = new DirectPhone({ files: { 'film.bin': file, 'small.txt': fileOf(300), 'empty.txt': new Uint8Array() } });
    await phone.connect();
    const response = await phone.get('film.bin');
    await new Promise(resolve => setTimeout(resolve, 400)); // A reader that takes its time.
    const waiting = phone.sentDirect;
    const got = new Uint8Array(await response.arrayBuffer());
    return { same: await sha(got) === await sha(file), length: response.headers.get('Content-Length'), waiting, unread: phone.mostUnread, relay: phone.relayRequests.length,
      small: (await (await phone.get('small.txt')).arrayBuffer()).byteLength, empty: (await (await phone.get('empty.txt')).arrayBuffer()).byteLength,
      missing: (await phone.get('gone.txt')).status, mode: phone.controller.mode, asked: phone.directRequests[0] };
  }, MB);
  expect(result).toMatchObject({ same: true, length: String(6 * MB), relay: 0, small: 300, empty: 0, missing: 404, mode: 'p2p' });
  expect(result.asked).toEqual({ path: '/api/file-content?path=film.bin', range: null });
  expect(result.waiting).toBeLessThan(3 * MB);
  expect(result.unread).toBeLessThanOrEqual(65 * 16_348);
});

test('when the direct link breaks, the relay goes on from the very next byte', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const file = fileOf(5 * MB);
    const phone = new DirectPhone({ files: { 'a.bin': file }, beforePiece: (offset, it) => { if (offset > 2 * MB) it.hangUp(); } });
    await phone.connect();
    const got = new Uint8Array(await (await phone.get('a.bin')).arrayBuffer());
    return { same: await sha(got) === await sha(file), relay: phone.relayRequests, sent: phone.sentDirect };
  }, MB);
  expect(result.same).toBe(true);
  expect(result.relay).toHaveLength(1);
  const from = Number(/^bytes=(\d+)-$/.exec(result.relay[0].range!)![1]);
  expect(from).toBeGreaterThan(0);
  expect(from).toBeLessThanOrEqual(result.sent);
});

test('a direct link that goes quiet is left after seconds, and taken up again once it works', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const file = fileOf(12 * MB);
    let held = false;
    const phone = new DirectPhone({ files: { 'a.bin': file }, beforePiece: async offset => { if (offset > 2 * MB && !held) { held = true; await new Promise(() => {}); } } });
    await phone.connect();
    // The relay sends a little at a time, so that there is something left to go back for.
    phone.relayAnswer = (bytes, start) => {
      let at = start;
      return new Response(new ReadableStream({ async pull(c) { await new Promise(r => setTimeout(r, 5)); if (at >= bytes.length) c.close(); else { c.enqueue(bytes.slice(at, at + 65_536)); at += 65_536; } } }),
        { status: 206, headers: { 'X-File-Version': 'v1', 'Content-Range': `bytes ${start}-${bytes.length - 1}/${bytes.length}` } });
    };
    phone.silent = false;
    const started = performance.now();
    const got = new Uint8Array(await (await phone.get('a.bin')).arrayBuffer());
    return { same: await sha(got) === await sha(file), ms: performance.now() - started, direct: phone.directRequests.map(r => r.range), relay: phone.relayRequests.length };
  }, MB);
  expect(result.same).toBe(true);
  expect(result.direct.length).toBe(2);
  expect(result.direct[1]).toMatch(/^bytes=\d+-$/);
  expect(result.relay).toBeLessThanOrEqual(1);
  expect(result.ms).toBeLessThan(15_000);
});

test('a link that looks open but is dead costs one short pause, however large the file', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const file = fileOf(24 * MB);
    const phone = new DirectPhone({ files: { 'a.bin': file }, beforePiece: async (offset, it) => { if (offset > 2 * MB) { it.silent = true; await new Promise(() => {}); } } });
    await phone.connect();
    phone.relayAnswer = (bytes, start) => {
      let at = start;
      return new Response(new ReadableStream({ async pull(c) { await new Promise(r => setTimeout(r, 5)); if (at >= bytes.length) c.close(); else { c.enqueue(bytes.slice(at, at + 65_536)); at += 65_536; } } }),
        { status: 206, headers: { 'X-File-Version': 'v1', 'Content-Range': `bytes ${start}-${bytes.length - 1}/${bytes.length}` } });
    };
    const reader = (await phone.get('a.bin')).body!.getReader();
    const got = new Uint8Array(file.length); const pauses: number[] = [];
    for (let at = 0, last = performance.now(); ;) {
      const { done, value } = await reader.read();
      pauses.push(performance.now() - last); last = performance.now();
      if (done) break;
      got.set(value, at); at += value.length;
    }
    pauses.sort((a, b) => b - a);
    return { same: await sha(got) === await sha(file), first: pauses[0], second: pauses[1], relay: phone.relayRequests.length, probes: phone.directRequests.length };
  }, MB);
  expect(result.same).toBe(true);
  expect(result.relay).toBe(1);
  expect(result.probes).toBeGreaterThan(1);
  expect(result.first).toBeLessThan(9_500);
  expect(result.second).toBeLessThan(2_000);
});

test('a small file opened while the direct link is being set up waits for it, but not for long', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async () => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: { 'a.txt': fileOf(300) } });
    phone.connecting = true;
    const early = phone.get('a.txt');
    await new Promise(resolve => setTimeout(resolve, 500));
    await phone.connect(); phone.connecting = false;
    const size = (await (await early).arrayBuffer()).byteLength;
    const relayBefore = phone.relayRequests.length;
    phone.hangUp(); phone.connecting = true; // Never gets there.
    const started = performance.now();
    await (await phone.get('a.txt')).arrayBuffer();
    const waited = performance.now() - started;
    phone.connecting = false;
    const again = performance.now();
    await (await phone.get('a.txt')).arrayBuffer();
    return { size, relayBefore, waited, noLink: performance.now() - again, relay: phone.relayRequests.length };
  });
  expect(result).toMatchObject({ size: 300, relayBefore: 0, relay: 2 });
  expect(result.waited).toBeGreaterThan(3_000);
  expect(result.waited).toBeLessThan(6_000);
  expect(result.noLink).toBeLessThan(1_000);
});

test('with neither route the download waits, and goes on when the relay is back', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const file = fileOf(4 * MB);
    const phone = new DirectPhone({ files: { 'a.bin': file }, beforePiece: (offset, it) => { if (offset > MB) it.hangUp(); } });
    await phone.connect();
    const works = phone.relayAnswer;
    const troubles = [() => { throw new TypeError('Failed to fetch'); }, () => Response.json({ error: 'NODE_UNREACHABLE' }, { status: 504 }),
      () => Response.json({ error: 'NODE_NOT_FOUND' }, { status: 404 })];
    phone.relayAnswer = (bytes, start) => (troubles.shift() ?? (() => works(bytes, start)))();
    const got = new Uint8Array(await (await phone.get('a.bin')).arrayBuffer());
    return { same: await sha(got) === await sha(file), relay: phone.relayRequests.length };
  }, MB);
  expect(result).toEqual({ same: true, relay: 4 });
});

test('two versions of a file are never joined, and a file that is gone says so', async ({ page }) => {
  await open(page);
  const errors = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, whyItFailed } = window.phones;
    const out: string[] = [];
    for (const change of ['version', 'gone', 'forbidden']) {
      const phone = new DirectPhone({ files: { 'a.bin': fileOf(4 * MB) }, beforePiece: (offset, it) => { if (offset > MB) { if (change === 'version') it.version = 'v2'; it.hangUp(); } } });
      await phone.connect();
      if (change === 'gone') phone.relayAnswer = () => Response.json({ error: 'file_not_found' }, { status: 404 });
      if (change === 'forbidden') phone.relayAnswer = () => Response.json({ error: 'PATH_NOT_ALLOWED' }, { status: 403 });
      out.push((await whyItFailed(await phone.get('a.bin')))?.message ?? 'joined');
    }
    return out;
  }, MB);
  expect(errors[0]).toContain('changed while it was downloading');
  expect(errors[1]).toContain('no longer there');
  expect(errors[2]).toContain('no longer open');
});

test('an older app on the phone keeps the relay, and is asked directly only once', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: { 'a.bin': fileOf(2 * MB) }, old: true });
    await phone.connect();
    const sizes = [];
    for (let i = 0; i < 2; i++) sizes.push((await (await phone.get('a.bin')).arrayBuffer()).byteLength);
    const refused = await phone.get('a.bin', { directOnly: true }).then(() => '', error => error.message);
    for (let tries = 0; phone.stopped < 2 && tries < 100; tries++) await new Promise(resolve => setTimeout(resolve, 20)); // On its way to the phone.
    return { sizes, direct: phone.directRequests.length, relay: phone.relayRequests.map(r => r.range), stopped: phone.stopped, refused };
  }, MB);
  expect(result).toEqual({ sizes: [2 * MB, 2 * MB], direct: 2, relay: [null, null], stopped: 2, refused: expect.stringContaining('Update Enablit') });
});

test('five files at once all arrive whole', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const files = Object.fromEntries([1, 2, 3, 4, 5].map(n => [`${n}.bin`, fileOf(2 * MB + n, n)]));
    const phone = new DirectPhone({ files });
    await phone.connect();
    const same = await Promise.all(Object.entries(files).map(async ([name, file]) => await sha(new Uint8Array(await (await phone.get(name)).arrayBuffer())) === await sha(file)));
    return { same, relay: phone.relayRequests.length };
  }, MB);
  expect(result).toEqual({ same: [true, true, true, true, true], relay: 0 });
});

test('a file that waits its turn while another keeps the link busy stays on it', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha } = window.phones;
    const files = { 'waits.bin': fileOf(3 * MB, 1), 'busy.bin': fileOf(3 * MB, 2) };
    let held = 0;
    // On a slow phone's Wi-Fi one of five files got nothing for over 8 s while the others were arriving.
    const phone = new DirectPhone({ files, beforePiece: async offset => {
      if (offset === 65 * 16_348 && !held++) await new Promise(resolve => setTimeout(resolve, 12_000));
      else if (offset > MB) await new Promise(resolve => setTimeout(resolve, 60));
    } });
    await phone.connect();
    const same = await Promise.all(Object.entries(files).map(async ([name, file]) => await sha(new Uint8Array(await (await phone.get(name)).arrayBuffer())) === await sha(file)));
    return { same, held: held > 0, relay: phone.relayRequests.length };
  }, MB);
  expect(result).toEqual({ same: [true, true], held: true, relay: 0 });
});

test('cancel stops both sides, on either route', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf } = window.phones;
    const phone = new DirectPhone({ files: { 'a.bin': fileOf(30 * MB) } });
    await phone.connect();
    const cancel = new AbortController();
    const reader = (await phone.get('a.bin', { signal: cancel.signal })).body!.getReader();
    await reader.read();
    cancel.abort(new DOMException('Transfer cancelled by the user.', 'AbortError'));
    const direct = await reader.read().then(async first => { while (!first.done) first = await reader.read(); return 'ended'; }, error => error.message);
    await new Promise(resolve => setTimeout(resolve, 300));
    const sent = phone.sentDirect;
    await new Promise(resolve => setTimeout(resolve, 300));
    phone.hangUp();
    let relayStopped = false;
    phone.relayAnswer = () => new Response(new ReadableStream({ pull(c) { c.enqueue(new Uint8Array(1000)); }, cancel() { relayStopped = true; } }), { status: 200 });
    const second = new AbortController();
    const other = (await phone.get('a.bin', { signal: second.signal })).body!.getReader();
    await other.read(); second.abort();
    await other.read().catch(() => {}); await new Promise(resolve => setTimeout(resolve, 50));
    return { direct, stopped: phone.stopped, still: phone.sentDirect - sent, sent, relayStopped };
  }, MB);
  expect(result).toMatchObject({ direct: 'Transfer cancelled by the user.', stopped: 1, still: 0, relayStopped: true });
  expect(result.sent).toBeLessThan(10 * MB);
});

test('Stop on the phone ends the download, on either route, and says so', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, whyItFailed } = window.phones;
    const run = async (when: 'told' | 'silent' | 'relay', folder = false) => {
      let done = false;
      const phone: InstanceType<typeof DirectPhone> = new DirectPhone({ files: { 'a.bin': fileOf(12 * MB) }, beforePiece: offset => {
        if (done || offset < 4 * MB) return;
        done = true;
        if (when === 'relay') phone.hangUp(); else phone.pressStop(when === 'told');
      } });
      await phone.connect();
      if (when === 'relay') phone.relayAnswer = (bytes, start) => {
        let at = start;
        return new Response(new ReadableStream({ pull(c) { if (at > 6 * MB) { phone.pressStop(false); c.error(new TypeError('network error')); return; } c.enqueue(bytes.slice(at, at + 65536)); at += 65536; } }),
          { status: 206, headers: { 'Content-Range': `bytes ${start}-${bytes.byteLength - 1}/${bytes.byteLength}`, 'X-File-Version': phone.version } });
      };
      const error = await whyItFailed(await (folder ? phone.controller.fetch(`${location.origin}/api/download-folder?path=a.bin`) : phone.get('a.bin')));
      return { name: error?.name, message: error?.message, asked: phone.directRequests.length + phone.relayRequests.length };
    };
    return { told: await run('told'), silent: await run('silent'), relay: await run('relay'), folder: await run('told', true) };
  }, MB);
  const stopped = { name: 'Error', message: 'This download was stopped on the device it came from. Nothing was saved.' };
  expect(result.told).toEqual({ ...stopped, asked: 1 }); // Nobody asks for the rest.
  expect(result.silent).toEqual({ ...stopped, asked: 2 });
  expect(result.relay).toEqual({ ...stopped, asked: 3 });
  expect(result.folder).toEqual({ ...stopped, asked: 1 }); // Not a RouteLostError, which would begin the zip again.
});

test('a download over the relay goes on after a break, returns to the direct link and hears about a Stop, although the relay names no size', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, sha, whyItFailed } = window.phones;
    const file = fileOf(12 * MB);
    const run = (at4MB: (phone: InstanceType<typeof DirectPhone>) => void | Promise<void>, breaks: boolean) => {
      const phone: InstanceType<typeof DirectPhone> = new DirectPhone({ files: { 'a.bin': file } });
      let done = false;
      phone.relayAnswer = (bytes, start) => {
        let at = start;
        const headers: Record<string, string> = { 'X-File-Version': phone.version };
        if (start) headers['Content-Range'] = `bytes ${start}-${bytes.byteLength - 1}/${bytes.byteLength}`;
        return new Response(new ReadableStream({ async pull(c) {
          if (!done && at >= 4 * MB) { done = true; await at4MB(phone); if (breaks) { c.close(); return; } }
          if (at >= bytes.byteLength) { c.close(); return; }
          await new Promise(resolve => setTimeout(resolve, 1));
          c.enqueue(bytes.slice(at, at + 65536)); at += 65536;
        } }), { status: start ? 206 : 200, headers });
      };
      return phone;
    };
    const size = file.byteLength;
    const broken = run(() => {}, true);
    const whole = await sha(new Uint8Array(await (await broken.get('a.bin', { size })).arrayBuffer()));
    const stopped = run(phone => phone.pressStop(false), true);
    const error = await whyItFailed(await stopped.get('a.bin', { size }));
    const joined = run(phone => phone.connect(), false);
    const viaBoth = await sha(new Uint8Array(await (await joined.get('a.bin', { size })).arrayBuffer()));
    const wrong = run(() => {}, true);
    const changed = await whyItFailed(await wrong.get('a.bin', { size: size + 5 }));
    return { same: whole === await sha(file), ranges: broken.relayRequests.map(r => r.range), stopped: error?.message, stoppedAsked: stopped.relayRequests.length,
      viaBoth: viaBoth === await sha(file), direct: joined.sentDirect, changed: changed?.message };
  }, MB);
  expect(result.same).toBe(true);
  expect(result.ranges).toEqual([null, `bytes=${4 * MB}-`]);
  expect(result.stopped).toBe('This download was stopped on the device it came from. Nothing was saved.');
  expect(result.stoppedAsked).toBe(2);
  expect(result.viaBoth).toBe(true);
  expect(result.direct).toBeGreaterThan(4 * MB);
  expect(result.changed).toBe('The file changed while it was downloading. Nothing was saved. Try again.');
});

test('a folder that loses the direct link says so, because its zip can only start again', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { DirectPhone, fileOf, whyItFailed } = window.phones;
    const zip = fileOf(3 * MB);
    let breaks = false;
    const phone = new DirectPhone({ files: { Trip: zip }, beforePiece: (offset, it) => { if (breaks && offset > MB) it.hangUp(); } });
    await phone.connect();
    const get = () => phone.controller.fetch(`${location.origin}/api/download-folder?path=Trip`);
    const whole = (await (await get()).arrayBuffer()).byteLength;
    breaks = true;
    return { whole, broken: (await whyItFailed(await get()))?.name ?? '', relay: phone.relayRequests.length };
  }, MB);
  expect(result).toEqual({ whole: 3 * MB, broken: 'RouteLostError', relay: 0 });
});

test('a file too large for memory goes to the disk, is checked there, and leaves nothing behind when it is wrong', async ({ page }) => {
  await open(page);
  const result = await page.evaluate(async MB => {
    const { readConsoleDownload } = await import('/src/app-v2/lib/consoleFiles.ts');
    const { openDiskSpool, canSpool, removeLeftovers } = await import('/src/app-v2/lib/diskSpool.ts');
    const { sha } = window.phones;
    const piece = window.phones.fileOf(MB);
    const size = 80 * MB;
    const make = () => { let n = 0; return new Response(new ReadableStream({ pull(c) { if (n++ < 80) c.enqueue(piece.slice()); else c.close(); } }), { headers: { 'Content-Length': String(size) } }); };
    const names = async () => { const all = []; for await (const name of (await navigator.storage.getDirectory() as any).keys()) all.push(name); return all.length; };
    const refused = await readConsoleDownload(make(), () => {}).then(() => '', (error: Error) => error.message);
    const wrong = await readConsoleDownload(make(), () => {}, { openSpool: openDiskSpool, expectedSha256: '0'.repeat(64) }).then(() => '', (error: Error) => error.message);
    const afterWrong = await names();
    const file = await readConsoleDownload(make(), () => {}, { openSpool: openDiskSpool, expectedBytes: size });
    const last = new Uint8Array(await file.slice(79 * MB).arrayBuffer());
    await removeLeftovers(); // Another tab tidying up must not take a file in use.
    const inUse = await names();
    await (await navigator.storage.getDirectory()).getFileHandle('enablit-download-crashed', { create: true });
    await removeLeftovers();
    return { can: canSpool(), refused, wrong, afterWrong, size: file.size, onDisk: file instanceof File, same: await sha(last) === await sha(piece), inUse, tidied: await names() };
  }, MB);
  expect(result.refused).toContain('64 MiB');
  expect(result.wrong).toContain('hash');
  expect(result).toMatchObject({ can: true, afterWrong: 0, size: 80 * MB, onDisk: true, same: true, inUse: 1, tidied: 1 });
});

/** The real console page, with the test phone behind its direct link. */
async function openConsole(page: Page, size: number) {
  await page.route('https://fonts.googleapis.com/**', route => route.fulfill({ contentType: 'text/css', body: '' }));
  const host = await installUiRepairHost(page);
  host.state.downloadMode = 'success';
  const file = host.files.find(entry => entry.name === UI_REPAIR_FILE)!;
  file.size = size;
  delete (file as { sha256?: string }).sha256;
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` })).toBeVisible();
  return { host, download: async () => {
    await page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ }).getByText(UI_REPAIR_FILE, { exact: true }).click();
    await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: /Download$/i }).click();
  } };
}

test('in the console, a file larger than memory allows is saved whole over the direct link, and not started over the relay', async ({ page }) => {
  const size = 70 * MB;
  const { host, download } = await openConsole(page, size);
  await page.evaluate(async () => { const { useWebRTCStore } = await import('/src/app/stores/useWebRTCStore.ts'); useWebRTCStore.getState().setConnectionState('fallback'); });
  await download();
  await expect(page.getByText(/larger than 64 MB need a direct connection/).first()).toBeVisible();
  expect(host.requests('/api/file-content').filter(call => !call.url.searchParams.has('thumb'))).toHaveLength(0);

  const expected = await page.evaluate(async ({ size, name }) => {
    const { DirectPhone, fileOf, sha } = await import('/tests/relay-auth/direct-phone.ts');
    const { useWebRTCStore } = await import('/src/app/stores/useWebRTCStore.ts');
    const file = fileOf(size);
    const phone = new DirectPhone({ files: { [name]: file, [`/${name}`]: file } });
    await phone.connect();
    useWebRTCStore.getState().setTransport(phone.transport);
    return sha(file);
  }, { size, name: UI_REPAIR_FILE });
  const saved = page.waitForEvent('download');
  await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: /Download$/i }).click();
  const hash = createHash('sha256');
  for await (const chunk of (await (await saved).createReadStream())!) hash.update(chunk);
  expect(hash.digest('hex')).toBe(expected);
  expect(host.requests('/api/file-content').filter(call => !call.url.searchParams.has('thumb'))).toHaveLength(0);
});

test('in the console, a folder whose direct link breaks is saved whole without an error', async ({ page }) => {
  const { host } = await openConsole(page, 4);
  await page.evaluate(async (name) => {
    const { DirectPhone, fileOf } = await import('/tests/relay-auth/direct-phone.ts');
    const { useWebRTCStore } = await import('/src/app/stores/useWebRTCStore.ts');
    const phone = new DirectPhone({ files: { [name]: fileOf(3 * 1024 * 1024), [`/${name}`]: fileOf(3 * 1024 * 1024) }, beforePiece: (offset, it) => { if (offset > 1024 * 1024) it.hangUp(); } });
    await phone.connect();
    useWebRTCStore.getState().setTransport(phone.transport);
    (window as any).phone = phone;
  }, UI_REPAIR_FOLDER);
  const saved = page.waitForEvent('download');
  await page.getByRole('button', { name: `Folder actions for ${UI_REPAIR_FOLDER}` }).click();
  await page.getByRole('complementary').filter({ hasText: 'File details' }).getByRole('button', { name: 'Download (.zip)' }).click();
  const chunks: Buffer[] = [];
  for await (const chunk of (await (await saved).createReadStream())!) chunks.push(Buffer.from(chunk));
  expect(Buffer.concat(chunks)).toEqual(UI_REPAIR_ZIP);
  expect(host.requests('/api/download-folder')).toHaveLength(1);
  expect(await page.evaluate(() => (window as any).phone.directRequests.length)).toBe(1);
  await expect(page.getByRole('alert')).toHaveCount(0);
});
