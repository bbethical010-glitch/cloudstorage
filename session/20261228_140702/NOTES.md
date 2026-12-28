# New website wording live (owner: "make the wording changes live all the way to 31")

- **What:** the 31 changes in `marketing/WEBSITE_WORDING.md` (main checkout, git-ignored), plus the share picture (`scripts/brand.mjs`, `public/brand/preview.png`), the Instagram link, and `APP.version` 1.18 -> 1.0.6 (`app/build.gradle.kts` on `main`), which the Google Play button now shows.
- **Before:** an unchanged build was the same as the live site in all 67 files. **After:** the new build is the same as the live site in all 67 files. Cloudflare Pages deployment `1430cceb`; the one before it, to go back to, is `1f14f12d`.
- **Checked:** typecheck, build, dist check, all 31 texts present and the old ones gone, no sideways scrolling at 1440, 390 and 320 px on nine views, headline measured inside the page in WebKit at the same widths. Not looked at in Safari itself.
- **Known when it went live:** the Google Play listing answered 404, so "Get it on Google Play" leads to a "not found" page. The relay on Render answered 503.
- **Left for the owner:** "test version" in the Terms, the founder page's "Coming soon".
- **Committed afterwards** on `feature/website-phone`, not pushed: the wording only. The legal pages, the publisher details and the 1.0.8 downloads (`src/releases.ts`) are live but still uncommitted in this folder, so publishing from the commit alone would bring back 1.0.7 and the old legal pages.
