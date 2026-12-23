/**
 * The Mac and Windows installers people can download now. `./gradlew :desktop:release` writes these facts into
 * desktop/build/release/release-<system>.json; copy them here only after `npm --prefix backend run publish:desktop` has
 * put the file online and checked it. null: not out yet, and the site says so by itself. The dashboard's "Newest … app"
 * comes last, because it sends people here.
 */
export interface Release { version: string; date: string; file: string; bytes: number; sha256: string }

export const DOWNLOADS = 'https://enablit-downloads.pratham07work.workers.dev';

export const RELEASES: { macos: Release | null; windows: Release | null } = {
  macos: null,
  windows: null,
};
