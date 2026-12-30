import { readConsoleDownload } from './consoleFiles';
import { decryptVaultFile } from '../../app/lib/crypto';
import { showablePhoto } from './heic';

/**
 * File preview in the console.
 *
 * Safety: what a preview shows is decided here by the file's extension, never by the type the phone reports, and a
 * fetched file is only ever shown from a Blob carrying the allowlisted type below. Nothing is opened inline at the
 * console's own address, so an HTML or script file on the drive can never run with the signed-in console's rights:
 * HTML and code show as plain text, SVG only inside <img>.
 */
export type PreviewKind = 'image' | 'video' | 'audio' | 'pdf' | 'text';
export interface PreviewType { kind: PreviewKind; mime: string }

const image = (mime: string): PreviewType => ({ kind: 'image', mime });
const video = (mime: string): PreviewType => ({ kind: 'video', mime });
const audio = (mime: string): PreviewType => ({ kind: 'audio', mime });
const TEXT: PreviewType = { kind: 'text', mime: 'text/plain;charset=utf-8' };

const TYPES: Record<string, PreviewType> = {
  jpg: image('image/jpeg'), jpeg: image('image/jpeg'), png: image('image/png'), gif: image('image/gif'),
  webp: image('image/webp'), avif: image('image/avif'), bmp: image('image/bmp'), ico: image('image/x-icon'),
  svg: image('image/svg+xml'), heic: image('image/heic'), heif: image('image/heif'),
  mp4: video('video/mp4'), m4v: video('video/mp4'), webm: video('video/webm'), mov: video('video/quicktime'),
  ogv: video('video/ogg'), mkv: video('video/x-matroska'),
  mp3: audio('audio/mpeg'), m4a: audio('audio/mp4'), aac: audio('audio/aac'), wav: audio('audio/wav'),
  ogg: audio('audio/ogg'), oga: audio('audio/ogg'), opus: audio('audio/ogg'), flac: audio('audio/flac'),
  pdf: { kind: 'pdf', mime: 'application/pdf' },
};
for (const ext of ['txt', 'text', 'md', 'markdown', 'csv', 'tsv', 'json', 'log', 'xml', 'yml', 'yaml', 'ini', 'conf', 'cfg',
  'toml', 'env', 'js', 'mjs', 'cjs', 'ts', 'tsx', 'jsx', 'css', 'scss', 'html', 'htm', 'py', 'kt', 'kts', 'java', 'c', 'h',
  'cpp', 'hpp', 'cs', 'rs', 'go', 'rb', 'php', 'swift', 'sh', 'bash', 'zsh', 'bat', 'ps1', 'sql', 'srt', 'vtt', 'gradle',
  'properties', 'gitignore', 'dockerfile']) TYPES[ext] = TEXT;

export function previewTypeFor(name: string): PreviewType | null {
  const lower = name.toLowerCase();
  const ext = lower.includes('.') ? lower.slice(lower.lastIndexOf('.') + 1) : lower === 'dockerfile' ? 'dockerfile' : '';
  return TYPES[ext] ?? null;
}

const MiB = 1024 * 1024;
/** Largest file each kind loads into the browser for a preview. Video and audio outside the vault stream instead. */
export const PREVIEW_LIMITS: Record<PreviewKind, number> = {
  image: 30 * MiB,
  pdf: 40 * MiB,
  text: 2 * MiB,
  video: 64 * MiB,
  audio: 64 * MiB,
};

/** True when this kind plays from a streaming address (outside the vault), so its size does not matter. */
export function streamsInPlace(type: PreviewType, inVault: boolean): boolean {
  return !inVault && (type.kind === 'video' || type.kind === 'audio');
}

type ConsoleRequest = (path: string, init?: RequestInit) => Promise<Response>;

/** A short-lived address (≤ 1 h, tied to this sign-in and this one file) that a <video> or <audio> can stream with seeking. */
export async function mediaStreamUrl(path: string, nodeId: string, request: ConsoleRequest, signal?: AbortSignal): Promise<string> {
  const response = await request(`/api/media/token?path=${encodeURIComponent(path)}`, { signal });
  if (!response.ok) throw new Error(`Your cloud didn't allow a preview of this file (HTTP ${response.status}).`);
  const payload: unknown = await response.json().catch(() => null);
  const token = payload && typeof payload === 'object' ? (payload as { token?: unknown }).token : undefined;
  if (typeof token !== 'string' || !token.trim()) throw new Error("Your cloud didn't send back a preview address.");
  // The phone matches the token to the exact path string it was issued for.
  const query = new URLSearchParams({ path, token: token.trim(), nodeId });
  return `/api/file-content?${query.toString()}`;
}

export interface PreviewFile { path: string; name: string; size: number; sha256?: string }

/** Fetches a file (checked against its listed size and hash), decrypts it when it is in the vault, and types it from the allowlist. */
export async function loadPreviewBlob(
  file: PreviewFile,
  type: PreviewType,
  request: ConsoleRequest,
  options: { signal?: AbortSignal; onProgress?: (bytes: number) => void; vaultKey?: CryptoKey | null } = {},
): Promise<Blob> {
  // Only looked at: the phone lists it as opened, and not among the files it sent.
  const response = await request(`/api/file-content?path=${encodeURIComponent(file.path)}&looking=true`, { signal: options.signal });
  if (!response.ok) {
    await response.body?.cancel().catch(() => {});
    throw new Error(`Couldn't load this file for a preview (HTTP ${response.status}).`);
  }
  const received = await readConsoleDownload(response, bytes => options.onProgress?.(bytes), {
    signal: options.signal,
    expectedBytes: file.size,
    expectedSha256: file.sha256,
  });
  const bytes = options.vaultKey ? await decryptVaultFile(options.vaultKey, received) : received;
  options.signal?.throwIfAborted();
  return new Blob([bytes], { type: type.mime });
}

/**
 * A picture as this browser can show it. When it can't be made here, the device that holds the file is asked for its own
 * small one, which phones make of nearly everything; never for the vault, whose files it can't read.
 */
export async function previewPicture(file: PreviewFile, blob: Blob, request: ConsoleRequest, inVault: boolean, signal?: AbortSignal): Promise<Blob> {
  try {
    return await showablePhoto(blob, signal);
  } catch (error) {
    signal?.throwIfAborted();
    if (inVault) throw new Error("This photo can't be shown here. Download it to open it.");
    const response = await request(`/api/file-content?path=${encodeURIComponent(file.path)}&thumb=640`, { signal });
    if (response.ok && response.headers.get('Content-Type')?.split(';')[0] === 'image/jpeg') return new Blob([await response.arrayBuffer()], { type: 'image/jpeg' });
    await response.body?.cancel().catch(() => {});
    console.error('A photo could not be shown:', error);
    throw new Error("This photo can't be shown here. Download it to open it.");
  }
}

/** Text for the preview, or null when the bytes do not look like text. */
export async function previewText(blob: Blob): Promise<string | null> {
  const text = new TextDecoder('utf-8', { fatal: false }).decode(await blob.arrayBuffer());
  if (text.length === 0) return '';
  let odd = 0;
  for (let index = 0; index < text.length; index++) {
    const code = text.charCodeAt(index);
    if (code === 0 || code === 0xfffd) odd++;
  }
  return odd / text.length > 0.01 ? null : text;
}
