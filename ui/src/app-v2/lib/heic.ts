/**
 * iPhone photos (HEIC) in browsers that can't show them, which is every one but Safari. The decoder is large, so it is
 * only fetched when such a photo is opened, and it is gone again afterwards with all the memory it took.
 */
const BRANDS = new Set(['heic', 'heix', 'heim', 'heis', 'hevc', 'hevx', 'mif1', 'msf1']);

/** By what is in the file: phones also send such photos with a name that ends in .jpg. */
export async function isHeic(photo: Blob): Promise<boolean> {
  const start = new Uint8Array(await photo.slice(0, 12).arrayBuffer());
  const word = (from: number) => String.fromCharCode(...start.subarray(from, from + 4));
  return start.length === 12 && word(4) === 'ftyp' && BRANDS.has(word(8));
}

function shownByBrowser(photo: Blob): Promise<boolean> {
  const url = URL.createObjectURL(photo);
  const image = new Image();
  return new Promise<boolean>(resolve => {
    image.onload = () => resolve(image.naturalWidth > 0);
    image.onerror = () => resolve(false);
    image.src = url;
  }).finally(() => URL.revokeObjectURL(url));
}

function dotsOf(bytes: ArrayBuffer, signal?: AbortSignal): Promise<ImageData> {
  const worker = new Worker(new URL('./heic.worker.ts', import.meta.url));
  return new Promise<ImageData>((resolve, reject) => {
    signal?.addEventListener('abort', () => reject(signal.reason), { once: true });
    worker.onerror = () => reject(new Error('The photo decoder did not start'));
    worker.onmessage = ({ data }: MessageEvent<{ error?: string; width: number; height: number; dots: ArrayBuffer }>) => {
      if (data.error) reject(new Error(data.error));
      else resolve(new ImageData(new Uint8ClampedArray(data.dots), data.width, data.height));
    };
    worker.postMessage(bytes, [bytes]);
  }).finally(() => worker.terminate());
}

/** [photo] as something this browser shows: itself, or a JPEG made of it. */
export async function showablePhoto(photo: Blob, signal?: AbortSignal): Promise<Blob> {
  if (!await isHeic(photo) || await shownByBrowser(photo)) return photo;
  signal?.throwIfAborted();
  const dots = await dotsOf(await photo.arrayBuffer(), signal);
  const canvas = document.createElement('canvas');
  canvas.width = dots.width;
  canvas.height = dots.height;
  canvas.getContext('2d')!.putImageData(dots, 0, 0);
  const jpeg = await new Promise<Blob | null>(resolve => canvas.toBlob(resolve, 'image/jpeg', 0.92));
  canvas.width = 0; // Safari keeps the memory of a canvas otherwise.
  if (!jpeg) throw new Error('This browser could not draw the photo');
  return jpeg;
}
