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
- `STORES.windows` / `STORES.macos`: add the real download URL and set `'live'` only for a signed, published build.
- `LEGAL.updated`: the date shown on the legal pages; change it whenever their text changes.
- `.well-known/assetlinks.json` still holds the **debug** signing fingerprint (copied from `github-pages/`).
  Replace it with the release SHA-256 before Play launch, or App Links will not verify for release installs.

## Routes kept from the old `github-pages/` site

Play Console and the app may already point at these, so they keep the same paths:
`/privacy/`, `/terms/` (Terms of Service), `/deletion/`, `/support/`, `/join` (App Links fallback) and
`/.well-known/assetlinks.json`. New: `/conditions/` (Terms & Conditions) and `404.html`.

## Publishing on GitHub Pages

The site is published from its own public repository, **bbethical010-glitch/enablit-website**, which holds only this
folder (the app repository is private, and the `bbethical010-glitch.github.io` user site is another project).

- `.github/workflows/pages.yml` there builds on every push to `main` with `SITE_BASE=/enablit-website/` and deploys
  through GitHub Actions (Settings, Pages, Source: GitHub Actions).
- Because the account's user site has a custom domain (memecapsule.wtf), GitHub serves this project site at
  `https://memecapsule.wtf/enablit-website/` until Enablit has a domain of its own.
- To update it from the app repository:
  `git subtree split --prefix=website feature/website -b website-export` then
  `git push https://github.com/bbethical010-glitch/enablit-website.git website-export:main`.
- When Enablit's domain is bought: add it under that repository's Settings, Pages, Custom domain; change the
  workflow's `SITE_BASE` to `/`; set `SITE.origin` in `src/config.ts`; and point the app's `APP_LINK_HOST` at it.
  Android App Links (`/join`, `/.well-known/assetlinks.json`) only verify at a domain's root, so they start working then.

## Keeping copies in sync

`src/styles/graphite-tokens.css` and `public/favicon.svg` are written by `scripts/design-tokens.mjs` and
`scripts/launcher-icons.mjs` with the console's copies, and their `--check` (run by `npm run check:ui`) fails if
they drift. `src/styles/brand.css`, `src/components/Weather.tsx` and `src/lib/weather.ts` are copied from the console
by hand; update them together.
