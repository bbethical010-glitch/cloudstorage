import { resolve } from 'node:path';
import { defineConfig, type Plugin } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';
import { sceneHtml } from './src/boot/scenes';

/**
 * A multi-page static site: every route is a real HTML file, so GitHub Pages serves /privacy/ and the others
 * without a router, and Android App Links keep /join and /.well-known/assetlinks.json at the root (base '/').
 * `npm run build` then prerenders each page (scripts/prerender.mjs) so the text is in the HTML.
 */
export const PAGES = ['index', 'how-it-works', 'download', 'about', 'founder', 'support', 'report', 'privacy', 'terms', 'conditions', 'deletion', 'join', 'get', '404'] as const;

const input = Object.fromEntries(PAGES.map((page) => [
  page,
  resolve(__dirname, page === 'index' || page === '404' ? `${page}.html` : `${page}/index.html`),
]));

/**
 * What search engines and link previews read, made from each page's own title, description and og:url, so no page can
 * say two different things. A page marked noindex gets no canonical address.
 */
const shareTags = (): Plugin => ({
  name: 'enablit-share-tags',
  transformIndexHtml(html) {
    const read = (re: RegExp) => re.exec(html)?.[1] ?? ''; const title = read(/<title>([^<]*)<\/title>/); const description = read(/name="description" content="([^"]*)"/); const url = read(/property="og:url" content="([^"]*)"/);
    if (!title || !description || !url) throw new Error('a page has no title, description or og:url');
    const image = `${new URL(url).origin}/brand/preview.png`; const alt = 'Put your drive online. The easy way. Enablit on a laptop, with a drive plugged in.';
    const meta: [string, string, string][] = [['property', 'og:locale', 'en_US'], ['property', 'og:image', image], ['property', 'og:image:type', 'image/png'], ['property', 'og:image:width', '1200'], ['property', 'og:image:height', '630'], ['property', 'og:image:alt', alt],
      ['name', 'twitter:card', 'summary_large_image'], ['name', 'twitter:title', title], ['name', 'twitter:description', description], ['name', 'twitter:image', image], ['name', 'twitter:image:alt', alt]];
    const tags = meta.map(([kind, key, content]) => `<meta ${kind}="${key}" content="${content}" />`);
    if (!html.includes('content="noindex"')) tags.unshift(`<link rel="canonical" href="${url}" />`);
    return html.replace('</head>', `  ${tags.join('\n    ')}\n  </head>`);
  },
});

/** Each page's own loading scene goes into its HTML (src/boot/scenes.ts), before the page itself. The home page has its own in index.html. */
const loadingScenes = (): Plugin => ({
  name: 'enablit-loading-scenes',
  transformIndexHtml(html) {
    const page = /data-page="([^"]+)"/.exec(html)?.[1] ?? ''; if (page === 'index') return html;
    const parts = sceneHtml(page, (/<title>([^<]*)<\/title>/.exec(html)?.[1] ?? '').split(': Enablit')[0]); if (!parts) throw new Error(`${page} has no loading scene`);
    return html.replace('</head>', () => `  ${parts[0]}\n  </head>`).replace('<div id="root">', () => `${parts[1]}\n    <div id="root">`);
  },
});

export default defineConfig({
  // '/' for a domain's root; a GitHub Pages project site sets SITE_BASE=/repo-name/ (see README).
  base: process.env.SITE_BASE || '/',
  plugins: [react(), tailwindcss(), shareTags(), loadingScenes()],
  // shadcn-style imports: "@/components/ui/..." is src/components/ui/...
  resolve: { alias: { '@': resolve(__dirname, 'src') } },
  build: { rollupOptions: { input } },
});
