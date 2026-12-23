import { env } from 'cloudflare:test';
import { beforeAll, describe, expect, it } from 'vitest';
import downloads, { type DownloadsEnv } from '../src/downloads/index';

const bucket = (env as unknown as DownloadsEnv).INSTALLERS;
const NAME = 'Enablit-1.2.0-mac-arm64.dmg';
const FILE = new Uint8Array(5000).map((_, i) => i % 251);
const get = (path: string, init: RequestInit = {}) => downloads.fetch(new Request(`https://d.example/${path}`, init) as never, { INSTALLERS: bucket });

beforeAll(async () => {
  await bucket.put(NAME, FILE);
  await bucket.put(`${NAME}.sha256`, `abc  ${NAME}\n`);
  await bucket.put('notes.txt', 'private');
});

describe('downloads', () => {
  it('hands out an installer whole, under its own name', async () => {
    const res = await get(NAME);
    expect(res.status).toBe(200);
    expect(res.headers.get('Content-Disposition')).toBe(`attachment; filename="${NAME}"`);
    expect(res.headers.get('X-Content-Type-Options')).toBe('nosniff');
    expect(new Uint8Array(await res.arrayBuffer())).toEqual(FILE);
    expect(await (await get(`${NAME}.sha256`)).text()).toBe(`abc  ${NAME}\n`);
  });

  it('goes on with a download that broke off', async () => {
    const etag = (await get(NAME)).headers.get('ETag')!;
    const part = async (range: string, more: Record<string, string> = {}) => {
      const res = await get(NAME, { headers: { Range: range, ...more } });
      return { status: res.status, range: res.headers.get('Content-Range'), bytes: new Uint8Array(await res.arrayBuffer()) };
    };
    expect(await part('bytes=4000-')).toEqual({ status: 206, range: 'bytes 4000-4999/5000', bytes: FILE.slice(4000) });
    expect(await part('bytes=0-99', { 'If-Range': etag })).toEqual({ status: 206, range: 'bytes 0-99/5000', bytes: FILE.slice(0, 100) });
    expect(await part('bytes=-10')).toEqual({ status: 206, range: 'bytes 4990-4999/5000', bytes: FILE.slice(4990) });
    expect((await part('bytes=0-99', { 'If-Range': '"another"' })).status).toBe(200);
    expect((await part('bytes=0-1,5-9')).status).toBe(200);
    expect((await part('bytes=9-2')).status).toBe(200);
    expect(await part('bytes=5000-')).toMatchObject({ status: 416, range: 'bytes */5000' });
  });

  it('answers HEAD and a known ETag without the file', async () => {
    const head = await get(NAME, { method: 'HEAD' });
    expect([head.status, head.headers.get('Content-Length'), head.body]).toEqual([200, '5000', null]);
    expect((await get(NAME, { headers: { 'If-None-Match': head.headers.get('ETag')! } })).status).toBe(304);
  });

  it('has nothing else: no list, no other file, no way to write', async () => {
    for (const path of ['notes.txt', `${NAME}/`, `x/${NAME}`, 'Enablit-1.2.0-mac-x64.dmg', 'Enablit-1.2.1-mac-arm64.dmg', 'Enablit-1.2.0-windows-x64.msi']) {
      expect((await get(path)).status, path).toBe(404);
    }
    for (const method of ['PUT', 'POST', 'DELETE']) expect((await get(NAME, { method })).status).toBe(405);
    const root = await get('');
    expect([root.status, root.headers.get('Location')]).toEqual([302, 'https://enablit.pages.dev/download/']);
  });
});
