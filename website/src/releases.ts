/**
 * The Mac and Windows installers people can download now. `./gradlew :desktop:release` writes these facts into
 * desktop/build/release/release-<system>.json; copy them here only after `npm --prefix backend run publish:desktop` has
 * put the file online and checked it. null: not out yet, and the site says so by itself. The dashboard's "Newest … app"
 * comes last, because it sends people here.
 */
export interface Release { version: string; date: string; file: string; bytes: number; sha256: string }

export const DOWNLOADS = 'https://enablit-downloads.pratham07work.workers.dev';

export const RELEASES: { macos: Release | null; windows: Release | null } = {
  macos: { version: '1.0.7', date: 'December 26, 2026', file: 'Enablit-1.0.7-mac-arm64.dmg', bytes: 102720279, sha256: '72e76e771a32fb8591fab0006735d3a1ee507e56e8f731c4fdc98b86a892d56a' },
  windows: { version: '1.0.7', date: 'December 26, 2026', file: 'Enablit-1.0.7-windows-x64.msi', bytes: 95068747, sha256: '43fd20ba917b06d523f5b7bc6ec717e9aaffb9b0b62ee2e7a8dab57e7839eebf' },
};
