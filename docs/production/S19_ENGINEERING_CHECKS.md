# S19 — reproducible engineering checks

S19 is the active implementation step for deterministic local and CI checks.
It does not close the deferred device, infrastructure, cryptographic-review or
other acceptance rows from S02–S18.

## Canonical commands

Use Node 22+, npm 10.9.8, Java 17 and the checked-in Gradle 8.7 wrapper.
From the repository root:

```bash
npm run check:install
PLAYWRIGHT_CHANNEL=chrome npm run check:ci # local macOS fallback when bundled Playwright Chromium is absent
npm run audit:high
```

`check:install` uses both lockfiles. `check:ci` runs the production-entry UI
typecheck, regenerates the embedded UI into both consumers, runs the app/relay
tests and packaging/lint tasks, and invokes the stable artifact-check wrapper.
The audit command is intentionally separate because it requires registry access
and should not be confused with a passing offline build.

The individual surfaces are also available:

```bash
npm --prefix ui run typecheck
npm --prefix ui run build:embedded
npm run check:gradle
npm run check:artifacts
```

## UI typecheck boundary

`ui/tsconfig.json` typechecks all `src/**/*.ts` and `src/**/*.tsx` files with
strict checking, bundler module resolution and no emitted files. The S19 repair
fixed the duplicate web UI toolkit, its aliases and the unreferenced console
helpers instead of excluding them from the gate. This keeps the repository-wide
check useful even for code that is not currently imported by the Vite entry.

`ui/tsconfig.tests.json` and `typecheck:s19` additionally typecheck the new
S19 fixture/spec against the Playwright and Node types. The full historical test
corpus still contains older absolute-import and implicit-`any` diagnostics and
is not silently included in this strict boundary; those tests remain covered
by Playwright execution and their own production fixtures.

The existing `typecheck:offline` project remains a focused check for durable
offline/upload modules. It is not a substitute for the entry-graph check.

## CI contract

`.github/workflows/android.yml` now uses Node 22 and `npm ci` for both lockfiles,
runs the same UI/Gradle/artifact gate, runs the high-severity npm audit and
uploads APK, AAB, relay JAR and build/test reports. The instrumentation workflow
uses the same Node/npm and embedded-asset packaging contract before launching
its emulator job.

The Render Dockerfile uses Node 22, `npm ci`, an executable Gradle wrapper and
the `/health/live` healthcheck. The root duplicate Dockerfile is kept aligned
for callers that still reference it. `.dockerignore` excludes generated UI,
build, test-report, documentation/session and unrelated platform output.

## Current evidence and blockers

## 2026-10-14T03:09:01+0530 final local evidence

After the dependency refresh, clean locked installs and the CI-equivalent local
gate passed:

- `npm ci && npm --prefix ui ci`: PASS.
- `PLAYWRIGHT_CHANNEL=chrome npm run check:ci`: PASS.
  - full browser suite: **110/110**, including a production-entry `WebConsole` route/file-list smoke;
  - app JVM tests: **270 tests / 42 suites**;
  - relay JVM tests: **55 tests / 7 suites**;
  - debug/release lint: **99/98 warnings, 2 information, zero errors**;
  - UI/app/relay trees and APK/AAB/JAR embedded assets: **5 byte-identical assets**;
  - artifact hashes and freshness floor: PASS;
  - source-set digest: `9d0867d68b089994174ac7072f5df8b65b69f5cc8c7886a79cd9cdd71e2cd2c2` over 168 build-input files;
  - artifact verifier: **39 documents / 151 local links**, ordered statuses `DONE:2`, `DEFERRED_TESTS:17`, `ACTIVE:1`, `PENDING:6`.
- `bash -n scripts/docker_smoke.sh`: PASS. The artifact verifier now reports a separate CI/container contract digest: `85ca3695d4c192a306692a6f72824e2fac54df7f62e6de375d4888899ddf2e4b` over 9 workflow/Docker/smoke inputs, so application artifact provenance does not silently omit the S19 pipeline contract.
- `python3 -m unittest discover -s scripts -p 'test_*.py'`: **6/6** verifier regression tests PASS.
- `npm run audit:high`: exit **0**. All high/critical findings are cleared; UI audit reports zero vulnerabilities. Root retains **3 moderate `uuid@7.0.3` findings** through Capacitor CLI → `xcode@3.0.1`; `npm audit fix --force` proposes a breaking/older CLI change and was not used. This residual is documented rather than silently suppressed.
- Direct dependency updates are locked to Capacitor `8.5.3`, `react-router 7.18.4`, and Vite `6.4.4`; compatible transitive fixes include `@xmldom/xmldom 0.8.15`, `brace-expansion 5.0.12`, and `tar 7.5.22`. The stale pnpm Vite override was removed because npm is the declared package manager.

## 2026-10-14T03:46:42+0530 dependency/container/final-review continuation

- The recorded toolchain is available locally: Node `v22.23.2`, npm `10.9.8`,
  and Java `17.0.15`.
- `npm audit --json` confirms the only root findings remain the three moderate
  advisory nodes `@capacitor/cli@8.5.3 -> xcode@3.0.1 -> uuid@7.0.3`; the
  affected `uuid` advisory is GHSA-w5hq-g745-h8pq. `npm audit fix --dry-run
  --json` proposes zero package changes and only the incompatible/older
  `@capacitor/cli@8.4.3` fix. No downgrade or forced audit repair was applied.
  `npm --prefix ui audit --json` remains clean.
- `bash -n scripts/docker_smoke.sh` passes. Running the smoke script still
  exits `127` before an image build because Docker is not installed locally;
  final review confirms both `Dockerfile` and `relay/Dockerfile` declare the
  `/health/live` healthcheck required by the smoke contract.
- `python3 -m unittest discover -s scripts -p 'test_*.py'` passes **6/6**, and
  `git diff --check` passes. The final status/diff review found only the
  intended S19 source, workflow, dependency, generated-asset, test, script and
  evidence changes; private `__agent__/` state remains preserved and generated
  Python cache files were removed.
- S19.5 remains open: Docker-capable container execution, GitHub-hosted CI for
  this unpushed tree and final production-test signal review are still required.

The plain local `npm run check:ci` command cannot launch the bundled
Playwright headless shell on this Mac because that browser binary is absent;
the installed Chrome channel passes the same 110 tests. CI installs Chromium
explicitly before invoking the canonical script.

`scripts/docker_smoke.sh` was executed and correctly failed closed with exit
127 because Docker is not installed in this workspace. The script now selects
a fresh port per image, requires the Docker healthcheck to become `healthy`,
and requests every asset referenced by the live index. No image build,
health/readiness or static-resource container result is claimed. Android
instrumentation still requires a connected device or configured emulator, and
GitHub-hosted CI has not been run from this unpushed working tree. S19 remains
ACTIVE pending container/CI evidence and final production-test signal review.
