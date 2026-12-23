/** What a cloud runs on. A phone's check-in has no `platform`: its body is older than the computers'. */
export const PLATFORMS = ['android', 'macos', 'windows'] as const;
export type Platform = (typeof PLATFORMS)[number];

/** Null when it is something this service doesn't know. */
export function parsePlatform(value: unknown): Platform | null {
  if (value === undefined) return 'android';
  return PLATFORMS.find((p) => p === value) ?? null;
}
