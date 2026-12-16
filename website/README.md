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

Android App Links need `/.well-known/assetlinks.json` at the root of the host, so the site must be a **user site**:
a public repository named exactly `bbethical010-glitch.github.io` (this repository is private, and a project site
would live under a sub-path). To publish:

1. Create the public repository `bbethical010-glitch.github.io` (once).
2. `npm run build` here, then copy everything in `dist/` (including the hidden `.nojekyll` and `.well-known/`)
   to the root of that repository, commit and push.
3. In that repository's Settings, Pages, choose "Deploy from a branch", `main`, `/ (root)`.

The `website` workflow builds and checks the site on every change and keeps the `dist/` output as a downloadable
artifact; it does not publish. When a domain is bought, set `SITE.origin` in `src/config.ts`, add a `CNAME` file to
`public/`, and update the app's `APP_LINK_HOST`.
