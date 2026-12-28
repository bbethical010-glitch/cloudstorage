/**
 * The Mac and Windows installers people can download now. `./gradlew :desktop:release` writes these facts into
 * desktop/build/release/release-<system>.json; copy them here only after `npm --prefix backend run publish:desktop` has
 * put the file online and checked it. null: not out yet, and the site says so by itself. The dashboard's "Newest … app"
 * comes last, because it sends people here.
 */
export interface Release { version: string; date: string; file: string; bytes: number; sha256: string }

export const DOWNLOADS = 'https://enablit-downloads.pratham07work.workers.dev';

export const RELEASES: { macos: Release | null; windows: Release | null } = {
  macos: { version: '1.0.8', date: 'December 27, 2026', file: 'Enablit-1.0.8-mac-arm64.dmg', bytes: 122663622, sha256: 'cc55439312cc226bcff90aeb082f17732031a332904ce127f35c1206481abab0' },
  windows: { version: '1.0.8', date: 'December 27, 2026', file: 'Enablit-1.0.8-windows-x64.msi', bytes: 125523738, sha256: '5938053ea9dbc1b93f30a75594109f4421a39ef4f17f64d621e0a0c066f7b7d7' },
};
