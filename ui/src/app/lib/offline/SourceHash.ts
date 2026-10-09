import { sha256 } from '@noble/hashes/sha2.js';

/** Exact whole-source identity with bounded reads, including large resumable inputs. */
export async function hashSource(blob: Blob, signal?: AbortSignal): Promise<string> {
  const digest = sha256.create();
  for (let offset = 0; offset < blob.size; offset += 1024 * 1024) {
    signal?.throwIfAborted();
    const bytes = new Uint8Array(await blob.slice(offset, offset + 1024 * 1024).arrayBuffer());
    signal?.throwIfAborted(); digest.update(bytes);
  }
  return [...digest.digest()].map(byte => byte.toString(16).padStart(2, '0')).join('');
}
