import { createHash } from 'node:crypto';
import { readFileSync } from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { expect, test, type Page } from '@playwright/test';
import { installUiRepairHost, seedConsoleSession, UI_REPAIR_CONSOLE, UI_REPAIR_FILE, UI_REPAIR_PICTURE } from './ui-repair-contract';

/**
 * iPhone photos in a browser that can't show them itself. These run the console as it is shipped, under the relay's own
 * rules for it (RelayWebSafety.consolePolicy): a decoder those rules stop would only fail once it is live.
 */
const SHIPPED = fileURLToPath(new URL('../../../relay/src/main/resources/static/', import.meta.url));
/** 96 by 64 dots, red on the left and blue on the right. */
const PHOTO = Buffer.from('AAAAJGZ0eXBoZWljAAAAAG1pZjFNaVBybWlhZk1pSEJoZWljAAABhW1ldGEAAAAAAAAAIWhkbHIAAAAAAAAAAHBpY3QAAAAAAAAAAAAAAAAAAAAAJGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAAADnBpdG0AAAAAAAEAAAAjaWluZgAAAAAAAQAAABVpbmZlAgAAAAABAABodmMxAAAAAOVpcHJwAAAAxGlwY28AAAATY29scm5jbHgAAgACAAaAAAAADGNsbGkAywBAAAAAFGlzcGUAAAAAAAAAYAAAAEAAAAAJaXJvdAAAAAAQcGl4aQAAAAADCAgIAAAAcGh2Y0MBA3AAAACwAAAAAAAe8AD8/fj4AAALA6AAAQAXQAEMAf//A3AAAAMAsAAAAwAAAwAecCShAAEAIkIBAQNwAAADALAAAAMAAAMAHqAUIEHBD4h7kWVTcCAgYAiiAAEACUQBwGFyyEBTJAAAABlpcG1hAAAAAAAAAAEAAQaBAgMFhoQAAAAeaWxvYwAAAABEAAABAAEAAAABAAABuQAAAD4AAAABbWRhdAAAAAAAAABOAAAAOigBr6NZRoF8//0nX//za+y++45M5iTz/ZvX3knH/y2P//rhDaUE//h5P//Jw132bjP0CxEMo7HAMYA=', 'base64');
/** The same, taken with the phone upright: its dots lie as above, and the file says to turn them. */
const TURNED = Buffer.from('AAAAJGZ0eXBoZWljAAAAAG1pZjFNaVBybWlhZk1pSEJoZWljAAABwm1ldGEAAAAAAAAAIWhkbHIAAAAAAAAAAHBpY3QAAAAAAAAAAAAAAAAAAAAAJGRpbmYAAAAcZHJlZgAAAAAAAAABAAAADHVybCAAAAABAAAADnBpdG0AAAAAAAEAAAA4aWluZgAAAAAAAgAAABVpbmZlAgAAAAABAABodmMxAAAAABVpbmZlAgAAAQACAABFeGlmAAAAABppcmVmAAAAAAAAAA5jZHNjAAIAAQABAAAA5WlwcnAAAADEaXBjbwAAABNjb2xybmNseAACAAIABoAAAAAMY2xsaQDLAEAAAAAUaXNwZQAAAAAAAABgAAAAQAAAAAlpcm90AwAAABBwaXhpAAAAAAMICAgAAABwaHZjQwEDcAAAALAAAAAAAB7wAPz9+PgAAAsDoAABABdAAQwB//8DcAAAAwCwAAADAAADAB5wJKEAAQAiQgEBA3AAAAMAsAAAAwAAAwAeoBQgQcEPiHuRZVNwICBgCKIAAQAJRAHAYXLIQFMkAAAAGWlwbWEAAAAAAAAAAQABBoECAwWGhAAAACxpbG9jAAAAAEQAAAIAAQAAAAEAAAIaAAAAPgACAAAAAQAAAfYAAAAkAAAAAW1kYXQAAAAAAAAAcgAAAAZFeGlmAABNTQAqAAAACAABARIAAwAAAAEABgAAAAAAAAAAADooAa+jWUaBfP/9J1//82vsvvuOTOYk8/2b195Lz/8tj//64Q2lBP/4eT//yiR99m4z9AsRDKOxwDGA', 'base64');
const policy = readFileSync(path.join(SHIPPED, '../../kotlin/com/pratham/cloudstorage/relay/RelayWebSafety.kt'), 'utf8')
  .match(/return "(script-src 'self')\$inline(; [^"]+)"/)!;

async function openShipped(page: Page) {
  const html = readFileSync(path.join(SHIPPED, 'index.html'), 'utf8');
  const inline = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(found => ` 'sha256-${createHash('sha256').update(found[1]).digest('base64')}'`).join('');
  await page.route(url => url.pathname === '/', route =>
    route.fulfill({ contentType: 'text/html', body: html, headers: { 'Content-Security-Policy': policy[1] + inline + policy[2] } }));
  await page.route(url => url.pathname.startsWith('/assets/'), route => {
    const name = path.basename(new URL(route.request().url()).pathname);
    const contentType = name.endsWith('.js') ? 'text/javascript' : name.endsWith('.css') ? 'text/css' : 'font/woff2';
    return route.fulfill({ contentType, body: readFileSync(path.join(SHIPPED, 'assets', name)) });
  });
  await page.setViewportSize({ width: 1280, height: 800 });
  await seedConsoleSession(page);
  await page.goto(UI_REPAIR_CONSOLE);
  await expect(page.getByText(UI_REPAIR_FILE, { exact: true }).first()).toBeVisible();
}

async function look(page: Page, name: string, bytes: Buffer, small?: () => void) {
  const host = await installUiRepairHost(page);
  host.files.push({ id: name, name, path: `/${name}`, isDirectory: false, size: bytes.length, lastModified: 1_700_000_100_000 });
  await page.route(url => url.pathname === '/api/file-content' && url.searchParams.get('path') === `/${name}`, route => {
    if (!new URL(route.request().url()).searchParams.has('thumb')) {
      return route.fulfill({ contentType: 'image/heic', body: bytes, headers: { 'Content-Length': String(bytes.length) } });
    }
    small?.();
    return route.fulfill({ contentType: 'image/jpeg', body: UI_REPAIR_PICTURE });
  });
  await openShipped(page);
  await page.locator('main section').filter({ hasText: /Files\s*\(\d+\)/ }).getByText(name, { exact: true }).click();
  return page.getByRole('complementary').filter({ hasText: 'File details' }).getByTestId('file-preview').getByRole('img', { name });
}

/** Its size, and the colour in the middle of each side. */
const seen = (image: Awaited<ReturnType<typeof look>>) => image.evaluate(async element => {
  const shown = element as HTMLImageElement;
  await shown.decode();
  const canvas = document.createElement('canvas');
  canvas.width = shown.naturalWidth;
  canvas.height = shown.naturalHeight;
  const draw = canvas.getContext('2d')!;
  draw.drawImage(shown, 0, 0);
  const at = (x: number, y: number) => {
    const [red, , blue] = draw.getImageData(canvas.width * x, canvas.height * y, 1, 1).data;
    return red > blue ? 'red' : 'blue';
  };
  return { width: canvas.width, height: canvas.height, left: at(0.25, 0.5), right: at(0.75, 0.5), top: at(0.5, 0.25), bottom: at(0.5, 0.75) };
});

test("an iPhone photo shows under the relay's own rules", async ({ page }) => {
  const complaints: string[] = [];
  page.on('console', message => { if (/Content Security Policy/i.test(message.text())) complaints.push(message.text()); });
  const image = await look(page, 'IMG_0042.HEIC', PHOTO);
  await expect(image).toBeVisible();
  expect(await seen(image)).toMatchObject({ width: 96, height: 64, left: 'red', right: 'blue' });
  expect(complaints).toEqual([]);
});

test('a photo taken upright stands upright, also with a name that says JPG', async ({ page }) => {
  const image = await look(page, 'IMG_0043.jpg', TURNED);
  await expect(image).toBeVisible();
  expect(await seen(image)).toMatchObject({ width: 64, height: 96, top: 'red', bottom: 'blue' });
});

test("a photo that can't be read here shows as the device's own small picture", async ({ page }) => {
  let asked = 0;
  const image = await look(page, 'IMG_0044.heic', Buffer.concat([PHOTO.subarray(0, 60), Buffer.alloc(300)]), () => { asked++; });
  await expect(image).toBeVisible();
  await expect.poll(() => image.evaluate(element => (element as HTMLImageElement).naturalWidth)).toBe(1);
  expect(asked).toBeGreaterThan(0);
});
