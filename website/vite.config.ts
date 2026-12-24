import { resolve } from 'node:path';
import { defineConfig } from 'vite';
import react from '@vitejs/plugin-react';
import tailwindcss from '@tailwindcss/vite';

/**
 * A multi-page static site: every route is a real HTML file, so GitHub Pages serves /privacy/ and the others
 * without a router, and Android App Links keep /join and /.well-known/assetlinks.json at the root (base '/').
 * `npm run build` then prerenders each page (scripts/prerender.mjs) so the text is in the HTML.
 */
export const PAGES = ['index', 'download', 'about', 'founder', 'support', 'report', 'privacy', 'terms', 'conditions', 'deletion', 'join', '404'] as const;

const input = Object.fromEntries(PAGES.map((page) => [
  page,
  resolve(__dirname, page === 'index' || page === '404' ? `${page}.html` : `${page}/index.html`),
]));

export default defineConfig({
  // '/' for a domain's root; a GitHub Pages project site sets SITE_BASE=/repo-name/ (see README).
  base: process.env.SITE_BASE || '/',
  plugins: [react(), tailwindcss()],
  // shadcn-style imports: "@/components/ui/..." is src/components/ui/...
  resolve: { alias: { '@': resolve(__dirname, 'src') } },
  build: { rollupOptions: { input } },
});
