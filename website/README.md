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

## How it is made

- **Skies** (`src/sky/`): the apps' nine weather states, each with its own colour field, moving canvas (`SkyCanvas`) and
  drawing (`WeatherSymbol`). Every page opens under one (`src/pages/PageSky.tsx`). They answer pointer, touch and keyboard, sleep
  off screen, and stand still under reduced motion.
- **Home** (`src/home/`): `Hero` is the owner's ribbon template (`src/components/ui/helix-ribbon-hero.tsx`), which ends in
  `AppShow`: the real app on a laptop and a phone, with buttons that work and a sky that follows its screen; `PlugIn` is the
  plug-a-drive-in toy; `WeatherBoard` explains the nine symbols and is also the help page's first answer.
- **Rules the build checks** (`scripts/check-dist.mjs`): heights in `svh`, no removed focus ring, one full set of sharing tags and one loading screen per page. The tags come from
  each page's title, description and `og:url` (`vite.config.ts`); the preview picture is `public/brand/preview.png` (`scripts/brand.mjs`).
- **Layout:** everything that sits beside something else uses the three columns of `.en-cols`, so a page has few left edges. Shadows on colour come from
  `--en-shadow`, a shade of what they fall on (`shadowOn` in `src/sky/skies.ts`).
- **Motion:** a sky that can't keep up draws less detail, and stands still before it would drop below 24 frames a second (`thrift` in `src/sky/SkyCanvas.tsx`).
- **Phones:** look at 390x664, 360x560 and 320x568, and sideways at 667x331. The home page's pinned stage is `100lvh` so its sky reaches behind a folded
  address bar; everything on it is laid out in `svh`. Chrome's phone view shows neither that bar nor Safari's faults, so also look in Safari: it
  ignored `perspective` on the ribbon's box, which is why the depth is part of the scene's transform.
- **Loading screens:** every page has its own, about its own subject, and each makes way for the page in its own way. The home page's is drawn
  in `index.html` and moved by `src/lib/boot.ts`; the others are drawn in `src/boot/scenes.ts`, moved by `src/boot/moves.ts`, and put into each
  page's HTML by `vite.config.ts`, so they show with the first paint. `src/boot/run.ts` is the clock they share. They play on arriving and on
  reload; all but the home page's also play, shorter, when coming from another page of the site. Never on Back, on links to a part of a page
  or under reduced motion. Any tap, key or scroll hurries them, the menu works meanwhile, and the page opens by itself if the script never
  arrives. No storage is used. A new page needs a scene in both files; the build stops without one.
- **Smoothness:** the ribbon follows the scroll on a spring, skies blend into each other, blocks ease in once (`src/lib/reveal.ts`) and pages
  fade into each other where the browser can (`@view-transition`). All of it is off under reduced motion.
- **Pictures:** `scripts/art/screens/` holds real screens of the apps, with example files. `scripts/screens.mjs` makes the ones on the
  laptop and phone from them (and says how they were drawn); `scripts/ribbon.mjs` draws the ribbon with six of them.
  `scripts/brand.mjs` writes the favicon, icons and share picture from the mark in `src/brand/Mark.tsx`. Both are run by hand.
- **The demo film** (`src/components/Demo.tsx`, on the home page and `/how-it-works/`): `public/film/`. Made from recordings of the real apps in the owner's
  `marketing/demo` folder, which isn't in this repository. It plays by itself, silently, when it is on the screen (after a press for visitors who asked for less motion or data).
  Fetched when the visitor gets near it and played from memory, because the host sends no parts of files. Phones get the smaller `enablit-demo-phone.mp4`.
- **The new mark is only on this website so far.** The apps still use the one from `scripts/launcher-icons.mjs`.

## Before it goes public

Everything the site states about stores, contact and legal details is in `src/config.ts`:

- `CONTACT.email`, `CONTACT.publisher`, `CONTACT.jurisdiction`: placeholders today. Fill them in and set
  `CONTACT.placeholder` to `false`, which removes the "Draft" notice from the legal pages.
- `FOUNDER` (photo, story) and `SOCIALS`: the founder page says "Coming soon" until `storyApproved` is true; `npm run dev` shows what is missing as dashed blanks, the built site leaves it out, and
  `npm run build` lists it.
- `REPORTS.problems`: problems and complaints from `/report/` open as an email until the control service answers browsers on
  `POST /v1/public/problem-reports` (one `corsPublic(c)` line in `backend/src/api/index.ts`, a test, and a deploy). Then set it to `true`.
  Reports about a shared link already go to the service. Don't test against the live one: set `VITE_CONTROL_API` to a local Worker.
- `SIGNUP.robotCheck`: the public key of the robot check on `/get/`. Empty: the form writes an email instead. Its script from Cloudflare is
  the only one the website loads from another address, only on that page and only once somebody starts the form.
  Everything about the page: docs/production/SIGNUP_SETUP.md.
- `STORES.googlePlay.status`: set to `'live'` once the Play listing is public; the buttons then link to it.
- Windows and Mac: `src/releases.ts`. `null` means "Coming soon". Fill in a release only when its installer is online and checked
  (docs/production/DESKTOP_DT6_DOWNLOADS.md); the home page, the FAQ and `/download/` then change by themselves.
- `LEGAL.updated`: the date shown on the legal pages; change it whenever their text changes.
- `.well-known/assetlinks.json` still holds the **debug** signing fingerprint (copied from `github-pages/`).
  Replace it with the release SHA-256 before Play launch, or App Links will not verify for release installs.

## Routes kept from the old `github-pages/` site

Play Console and the app may already point at these, so they keep the same paths:
`/privacy/`, `/terms/` (Terms of Service), `/deletion/`, `/support/`, `/join` (App Links fallback) and
`/.well-known/assetlinks.json`. New: `/how-it-works/`, `/about/`, `/founder/`, `/report/`, `/conditions/` (Terms & Conditions), `/get/` (asking for a link; "Sign up" in the menu), `404.html`, and `/download/`, which Enablit for Mac and Windows opens when there is a
newer version: **never move it.**

## Publishing

The site's address is **https://getenablit.com**, a custom domain of the Cloudflare Pages project `enablit`, built at the root (`/`).
The domain is registered at Hostinger; its DNS is in the same Cloudflare account. The first address, https://enablit.pages.dev,
**has to keep working for ever**: installed apps open `/download/`, `/support/`, `/privacy/` and `/terms/` there.
Its source is the public repository **bbethical010-glitch/enablit-website**, which holds only this folder.

- **From this machine:** `npm run build`, then
  `npx wrangler pages deploy dist --project-name=enablit --branch=main` (wrangler is logged in through `backend/`).
- **Automatically:** `.github/workflows/cloudflare.yml` in that repository builds and checks every push, and deploys
  once the repository has the secrets `CLOUDFLARE_API_TOKEN` (Cloudflare Pages: Edit) and `CLOUDFLARE_ACCOUNT_ID`.
- **Updating that repository from here:**
  `git subtree split --prefix=website feature/website -b website-export` then
  `git push https://github.com/bbethical010-glitch/enablit-website.git website-export:main`.
- **The address** is `SITE.origin` in `src/config.ts`, the `og:url` of every page and `public/robots.txt`. The robot check of `/get/`
  accepts only the hostnames entered in its Turnstile widget (error 110200 means the address is missing there).
- **Settings of the domain in Cloudflare that must stay off**, because they change the pages: Email Address Obfuscation, Precursor (adds a
  script and sets cookies, and the privacy policy says the website sets none) and Bot Preference Sync (rewrites `robots.txt`). The
  records of Hostinger's email have to be "DNS only".
- **Android App Links:** `/join` and `/.well-known/assetlinks.json` are served at the root, so they can work as soon as
  `APP_LINK_HOST` points at this host and the release signing fingerprint is in `assetlinks.json`.

GitHub Pages is not used: the account's user site has a custom domain (memecapsule.wtf, another project), so GitHub
would serve this site under it. A sub-path build is still possible with `SITE_BASE=/path/ npm run build`.

## Keeping copies in sync

`src/styles/graphite-tokens.css` is written by `scripts/design-tokens.mjs` with the console's copy. The weather drawings in
`src/sky/WeatherSymbol.tsx` and their timings in `src/styles/brand.css` follow the console's by hand.
