# Compose Preview Screenshot Testing

## Scope

This is a host-side Compose preview workflow. It does not require an Android OS image, AVD, physical device, emulator, or `adb` target. It validates rendered composable previews and compares them with checked-in reference PNGs.

## Configuration

- Root plugin: `com.android.compose.screenshot` `0.0.1-alpha10`.
- App plugin: `com.android.compose.screenshot`.
- Minimum compatible build tooling for this plugin in this project: AGP `8.5.2`, Gradle `8.7`; Kotlin `1.9.22`, Compose compiler `1.5.10`, compile/target SDK remain `34`.
- `android.experimental.enableScreenshotTest=true` is present in `gradle.properties` and `android.experimental.enableScreenshotTest` is also set in the app `android {}` block.
- Screenshot dependencies are scoped to `screenshotTestImplementation`: validation API `0.0.1-alpha10`, Compose `ui-tooling`, and Guava `33.3.1-jre`. The Guava override is isolated to the screenshot configuration because the host renderer needs `Sets.toImmutableEnumSet()` while the production app dependency graph contains an older Android Guava variant through AdMob.
- Test source: `app/src/screenshotTest/kotlin/com/pratham/cloudstorage/TouchFirstDashboardScreenshotTest.kt`.
- Reference source: `app/src/screenshotTestDebug/reference/`.
- HTML report: `app/build/reports/screenshotTest/preview/debug/index.html`.

## Commands

Generate/update reference images:

```bash
./gradlew :app:updateDebugScreenshotTest --console=plain
```

Validate the current previews against the references:

```bash
./gradlew validateDebugScreenshotTest --console=plain
```

Use the update task only when a reviewed UI change intentionally changes the baseline. A normal validation run must compare against the existing reference and fail on a visual difference.

## Initial baseline evidence — 2026-10-10

The requested first validation was attempted before a reference existed. It reached the renderer and failed with `ImageVerifier.kt:38` / missing reference, which is expected for a new screenshot test. The official `updateDebugScreenshotTest` task then generated the baseline, and the requested validation was rerun successfully.

Final validation:

- `./gradlew validateDebugScreenshotTest --console=plain` — **PASS**.
- Result: 1 test, 0 errors, 0 failures, 0 skipped, 100% success.
- Preview: `touchFirstDashboardIdleScreenshot`, 412x915 dp.
- Baseline: `app/src/screenshotTestDebug/reference/com/pratham/cloudstorage/TouchFirstDashboardScreenshotTestKt/touchFirstDashboardIdleScreenshot_Dashboard idle_d68bd20d_0.png`.
- PNG dimensions: 1082x2402 pixels.
- Baseline SHA-256: `3257bd3073cdc522f502610d1fd88896d39f1c4aee7e32660a7badabdc566e3c`.
- Report: `app/build/reports/screenshotTest/preview/debug/index.html`.

Post-integration compatibility checks:

- `./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain` — **PASS**; existing 185 app tests / 24 suites.
- `python3 session/20261004_025831/verify_s04_artifacts.py` — **PASS**; embedded asset parity and workflow/evidence invariants remain valid.
- `git diff --check` — **PASS**.
- No SDK image download, AVD creation, emulator launch or base SDK mutation was performed.

The generated dashboard image visibly includes the current **View logs** control and bottom navigation. This is a baseline for regression comparison, not device accessibility or runtime behavior proof.
