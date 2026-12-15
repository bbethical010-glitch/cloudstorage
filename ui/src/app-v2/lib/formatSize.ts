/**
 * One way to show sizes across the console: decimal units (1 KB = 1,000 bytes), as Android, the Enablit app and the
 * phone-storage bar do. The console used to mix decimal GB with binary MB, so one file could read 39.5 MB in one
 * place and 41.5 MB in another.
 */
export function formatSize(bytes: number): string {
  if (!Number.isFinite(bytes) || bytes < 0) return '—';
  if (bytes >= 1e9) return `${(bytes / 1e9).toFixed(1)} GB`;
  if (bytes >= 1e6) return `${(bytes / 1e6).toFixed(1)} MB`;
  if (bytes >= 1e3) return `${(bytes / 1e3).toFixed(1)} KB`;
  return `${bytes} ${bytes === 1 ? 'byte' : 'bytes'}`;
}
