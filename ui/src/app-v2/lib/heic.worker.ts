/*! With libheif and libde265 (libheif-js), Copyright struktur AG and Dirk Farin, GNU LGPL 3. Source: https://github.com/strukturag/libheif and https://github.com/catdad-experiments/libheif-js */
// Turns one HEIC photo into dots, away from the page so that nothing on it stands still. Plain JavaScript on purpose:
// the relay's rules for this page allow no WebAssembly and no script from a blob (RelayWebSafety.consolePolicy).
import libheif from 'libheif-js';

/** A photo says itself how large it is, before anything is made of it. */
const MOST_PIXELS = 120_000_000;

const page = self as unknown as { onmessage: ((event: MessageEvent<ArrayBuffer>) => void) | null; postMessage(message: unknown, transfer?: Transferable[]): void };

page.onmessage = event => {
  try {
    const photo = new libheif.HeifDecoder().decode(new Uint8Array(event.data))[0];
    if (!photo) throw new Error('No photo inside');
    const width = photo.get_width();
    const height = photo.get_height();
    if (!(width > 0 && height > 0) || width * height > MOST_PIXELS) throw new Error('Too large');
    photo.display({ data: new Uint8ClampedArray(width * height * 4), width, height }, shown => {
      if (!shown) page.postMessage({ error: 'Not readable' });
      else page.postMessage({ width, height, dots: shown.data.buffer }, [shown.data.buffer]);
    });
  } catch (error) {
    page.postMessage({ error: error instanceof Error ? error.message : 'Not readable' });
  }
};
