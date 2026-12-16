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

**Don't use the `bbethical010-glitch.github.io` repository.** That user site is a different project (Meme Capsule,
served at memecapsule.wtf); publishing there would replace it.

Use a separate **public** repository for this site (this repository is private), for example `enablit-site`:

1. Build for the sub-path GitHub serves a project site at:
   `SITE_BASE=/enablit-site/ npm run build` (the name between the slashes must match the repository name).
   Because the account's user site has a custom domain, the project site appears at
   `https://memecapsule.wtf/enablit-site/` until Enablit has a domain of its own.
2. Copy everything in `dist/` (including the hidden `.nojekyll` and `.well-known/`) to the root of that repository,
   commit and push, then in its Settings, Pages, choose "Deploy from a branch", `main`, `/ (root)`.
3. When Enablit's domain is bought: add it as the custom domain in that repository's Pages settings (a `CNAME` file
   in `public/` keeps it across deploys), rebuild with the default base (`npm run build`), set `SITE.origin` in
   `src/config.ts`, and set the app's `APP_LINK_HOST` to the domain.

Android App Links (`/join`, `/.well-known/assetlinks.json`) only verify at the root of a host, so they start working
at step 3. Until then the app's link host stays as configured (`APP_LINK_HOST`, default `invite.easystoragecloud.app`).

The `website` workflow builds and checks the site on every change and keeps `dist/` as a downloadable artifact; it
does not publish.

## Keeping copies in sync

`src/styles/graphite-tokens.css` and `public/favicon.svg` are written by `scripts/design-tokens.mjs` and
`scripts/launcher-icons.mjs` with the console's copies, and their `--check` (run by `npm run check:ui`) fails if
they drift. `src/styles/brand.css`, `src/components/Weather.tsx` and `src/lib/weather.ts` are copied from the console
by hand; update them together.
