/**
 * The installers, from a private R2 bucket. Only names an installer can have are looked up, so nothing else that may
 * ever lie in the bucket is reachable, and nothing here lists or writes. A published file never changes: a mistake is
 * corrected with a new version (scripts/publish-desktop.mjs refuses to replace one), so caches may keep it for ever.
 */
export interface DownloadsEnv {
  INSTALLERS: R2Bucket;
}

const FILE = /^Enablit-[1-9]\d{0,2}\.\d{1,3}\.\d{1,5}-(?:mac-arm64\.dmg|windows-x64\.msi)(\.sha256)?$/;
const PAGE = 'https://enablit.pages.dev/download/';

const plain = (status: number, text: string, headers: Record<string, string> = {}) =>
  new Response(text, { status, headers: { 'Content-Type': 'text/plain; charset=utf-8', 'X-Content-Type-Options': 'nosniff', 'Cache-Control': 'no-store', ...headers } });

export default {
  async fetch(request: Request, env: DownloadsEnv): Promise<Response> {
    if (request.method !== 'GET' && request.method !== 'HEAD') return plain(405, 'Not allowed.\n', { Allow: 'GET, HEAD' });
    const name = new URL(request.url).pathname.slice(1);
    if (name === '') return Response.redirect(PAGE, 302);
    const match = FILE.exec(name);
    if (!match) return plain(404, `This file isn't here. All downloads: ${PAGE}\n`);

    const about = await env.INSTALLERS.head(name);
    if (!about) return plain(404, `This version isn't here. All downloads: ${PAGE}\n`);
    const headers = new Headers({
      'Content-Type': match[1] ? 'text/plain; charset=utf-8' : 'application/octet-stream',
      'Content-Disposition': `attachment; filename="${name}"`,
      'Cache-Control': 'public, max-age=31536000, immutable',
      'X-Content-Type-Options': 'nosniff',
      'Accept-Ranges': 'bytes',
      ETag: about.httpEtag,
    });
    if (request.headers.get('If-None-Match') === about.httpEtag) return new Response(null, { status: 304, headers });

    // A broken download goes on where it stopped, but only of the same file.
    const range = request.method === 'GET' && [null, about.httpEtag].includes(request.headers.get('If-Range')) ? rangeOf(request.headers.get('Range'), about.size) : null;
    if (range === 'outside') return plain(416, 'There is no such part.\n', { 'Content-Range': `bytes */${about.size}` });
    if (range) headers.set('Content-Range', `bytes ${range.offset}-${range.offset + range.length - 1}/${about.size}`);
    headers.set('Content-Length', String(range ? range.length : about.size));
    if (request.method === 'HEAD') return new Response(null, { headers });
    const file = await env.INSTALLERS.get(name, range ? { range } : undefined);
    if (!file) return plain(404, `This version isn't here. All downloads: ${PAGE}\n`);
    return new Response(file.body, { status: range ? 206 : 200, headers });
  },
} satisfies ExportedHandler<DownloadsEnv>;

/** One part, as browsers ask for it. Anything else (null) gets the whole file, which is always a right answer. */
function rangeOf(header: string | null, size: number): { offset: number; length: number } | 'outside' | null {
  const asked = /^bytes=(\d{0,15})-(\d{0,15})$/.exec(header ?? '');
  if (!asked || (!asked[1] && !asked[2])) return null;
  const from = asked[1] ? Number(asked[1]) : Math.max(0, size - Number(asked[2]));
  const to = asked[1] && asked[2] ? Math.min(Number(asked[2]), size - 1) : size - 1;
  if (asked[1] && asked[2] && Number(asked[2]) < from) return null;
  if (from >= size) return 'outside';
  return { offset: from, length: to - from + 1 };
}
