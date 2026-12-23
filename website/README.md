# Enablit website

The public site: marketing, setup guide, downloads, about, FAQ and the legal pages. Static and multi-page
(every route is a real HTML file), built with Vite, React, Tailwind 4 and Motion on the Graphite Signal tokens
(`src/styles/graphite-tokens.css` is a copy of the console's generated tokens).

```bash
npm install
npm run dev       # http://localhost:4180
npm run build     # typecheck, build, prerender every page, check dist/
npm run preview   # serve dist/ at http://localhost:4181, the way GitHub Pages will
```

## Design preview: the stencil hero

`/stencil/` is the same page with a second hero to compare against the map hero at `/`: the
`SplashStencilHero` component in `src/components/ui/` (shadcn-style path, imported as `@/components/ui/...`), with
Enablit's words in `src/home/StencilHero.tsx` and the Graphite tokens as its paper, ink and paint, light and dark.
Its display face (Anton) is self-hosted like the other fonts. The page is `noindex`; delete it, or swap it in for the
map hero in `src/Site.tsx`, once a design is chosen.

## Before it goes public

Everything the site states about stores, contact and legal details is in `src/config.ts`:

- `CONTACT.email`, `CONTACT.publisher`, `CONTACT.jurisdiction`: placeholders today. Fill them in and set
  `CONTACT.placeholder` to `false`, which removes the "Draft" notice from the legal pages.
- `STORES.googlePlay.status`: set to `'live'` once the Play listing is public; the buttons then link to it.
- Windows and Mac: `src/releases.ts`. `null` means "Coming soon". Fill in a release only when its installer is online and checked
  (docs/production/DESKTOP_DT6_DOWNLOADS.md); the home page, the FAQ and `/download/` then change by themselves.
- `LEGAL.updated`: the date shown on the legal pages; change it whenever their text changes.
- `.well-known/assetlinks.json` still holds the **debug** signing fingerprint (copied from `github-pages/`).
  Replace it with the release SHA-256 before Play launch, or App Links will not verify for release installs.

## Routes kept from the old `github-pages/` site

Play Console and the app may already point at these, so they keep the same paths:
`/privacy/`, `/terms/` (Terms of Service), `/deletion/`, `/support/`, `/join` (App Links fallback) and
`/.well-known/assetlinks.json`. New: `/conditions/` (Terms & Conditions), `404.html`, and `/download/`, which Enablit for Mac and Windows opens when there is a
newer version: **never move it.**

## Publishing

The site is live at **https://enablit.pages.dev** on Cloudflare Pages (project `enablit`), built at the root (`/`).
Its source is the public repository **bbethical010-glitch/enablit-website**, which holds only this folder.

- **From this machine:** `npm run build`, then
  `npx wrangler pages deploy dist --project-name=enablit --branch=main` (wrangler is logged in through `backend/`).
- **Automatically:** `.github/workflows/cloudflare.yml` in that repository builds and checks every push, and deploys
  once the repository has the secrets `CLOUDFLARE_API_TOKEN` (Cloudflare Pages: Edit) and `CLOUDFLARE_ACCOUNT_ID`.
- **Updating that repository from here:**
  `git subtree split --prefix=website feature/website -b website-export` then
  `git push https://github.com/bbethical010-glitch/enablit-website.git website-export:main`.
- **When Enablit's domain is bought:** add it to the Pages project (Custom domains), set `SITE.origin` in
  `src/config.ts`, and point the app's `APP_LINK_HOST` at it.
- **Android App Links:** `/join` and `/.well-known/assetlinks.json` are served at the root, so they can work as soon as
  `APP_LINK_HOST` points at this host and the release signing fingerprint is in `assetlinks.json`.

GitHub Pages is not used: the account's user site has a custom domain (memecapsule.wtf, another project), so GitHub
would serve this site under it. A sub-path build is still possible with `SITE_BASE=/path/ npm run build`.

## Keeping copies in sync

`src/styles/graphite-tokens.css` and `public/favicon.svg` are written by `scripts/design-tokens.mjs` and
`scripts/launcher-icons.mjs` with the console's copies, and their `--check` (run by `npm run check:ui`) fails if
they drift. `src/styles/brand.css`, `src/components/Weather.tsx` and `src/lib/weather.ts` are copied from the console
by hand; update them together.
