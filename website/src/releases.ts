/**
 * The Mac and Windows installers people can download now. `./gradlew :desktop:release` writes these facts into
 * desktop/build/release/release-<system>.json; copy them here only after `npm --prefix backend run publish:desktop` has
 * put the file online and checked it. null: not out yet, and the site says so by itself. The dashboard's "Newest … app"
 * comes last, because it sends people here.
 */
export interface Release { version: string; date: string; file: string; bytes: number; sha256: string }

export const DOWNLOADS = 'https://enablit-downloads.pratham07work.workers.dev';

export const RELEASES: { macos: Release | null; windows: Release | null } = {
  macos: { version: '1.0.0', date: 'December 24, 2026', file: 'Enablit-1.0.0-mac-arm64.dmg', bytes: 88962457, sha256: '9a85fefd45eb530893a27c638926055276296679dbec12635da4dd4aad6b5185' },
  windows: { version: '1.0.0', date: 'December 24, 2026', file: 'Enablit-1.0.0-windows-x64.msi', bytes: 80043371, sha256: '6c9b886f2c1b897ac9a023e57499eba3efe43f29d6019c0c10f0f3f2d61e8b6e' },
};
