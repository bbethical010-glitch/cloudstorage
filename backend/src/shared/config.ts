import { MODES, type SignupMode } from './signups';

/**
 * Remote configuration keys. Each key has a validator and a default; unknown keys are rejected.
 * `public` keys are served to phones, the console and the website; `sensitive` keys need a fresh
 * passkey confirmation to change.
 */
export interface ConfigDefinition<T> {
  key: string;
  label: string;
  description: string;
  defaultValue: T;
  public: boolean;
  sensitive: boolean;
  /** Whether a shipped client reads this yet. Shown honestly in the dashboard. */
  consumedBy: string | null;
  parse(value: unknown): T;
}

const PROBE_INTERVALS = [5, 10, 15, 30, 60, 180, 360, 720, 1440] as const;

function int(min: number, max: number) {
  return (value: unknown): number => {
    if (typeof value !== 'number' || !Number.isInteger(value) || value < min || value > max) {
      throw new ConfigError(`must be a whole number between ${min} and ${max}`);
    }
    return value;
  };
}

export class ConfigError extends Error {}

/** The Mac and Windows app's versions are three plain numbers (desktop/gradle.properties); its installers need them so. */
export const DESKTOP_VERSION = /^[1-9]\d{0,2}\.(0|[1-9]\d{0,2})\.(0|[1-9]\d{0,4})$/;

/** Below 0: [a] is older than [b]. By number, so that 1.10.0 comes after 1.9.0. */
export function compareVersions(a: string, b: string): number {
  const [left, right] = [a, b].map((v) => v.split('.').map(Number));
  for (let i = 0; i < 3; i++) if (left[i] !== right[i]) return left[i] - right[i];
  return 0;
}

function version(value: unknown): string {
  if (typeof value !== 'string') throw new ConfigError('must be text');
  const trimmed = value.trim();
  if (trimmed && !DESKTOP_VERSION.test(trimmed)) throw new ConfigError('must be three numbers like 1.2.0, or empty');
  return trimmed;
}

const latest = <K extends string>(key: K, system: string) =>
  ({
    key,
    label: `Newest ${system} app`,
    description: `Computers with an older version say that a new one is ready and open the download page. Set it only once the installer is published and checked. Empty says nothing.`,
    defaultValue: '',
    public: true,
    sensitive: true,
    consumedBy: 'computer app (not released)',
    parse: version,
  }) satisfies ConfigDefinition<string>;

const oldest = <K extends string>(key: K, system: string) =>
  ({
    key,
    label: `Oldest ${system} app that may be used`,
    description: `Older versions ask for the update before anything else. Their cloud stays on meanwhile. For versions that must not be used any more; it can't be newer than the newest one. Empty turns the check off.`,
    defaultValue: '',
    public: true,
    sensitive: true,
    consumedBy: 'computer app (not released)',
    parse: version,
  }) satisfies ConfigDefinition<string>;

/** Empty, or an https address on [host]. */
const linkOn = (host: string) => (value: unknown): string => {
  if (typeof value !== 'string') throw new ConfigError('must be text');
  const trimmed = value.trim();
  if (trimmed && !(URL.canParse(trimmed) && trimmed.startsWith(`https://${host}/`) && trimmed.length <= 300 && !/[\s<>"]/.test(trimmed))) throw new ConfigError(`must start with https://${host}/, or be empty`);
  return trimmed;
};

export const CONFIG_DEFINITIONS = [
  {
    key: 'min_app_version_code',
    label: 'Minimum app version code',
    description: 'Phones below this versionCode cannot use the app until they update. Raise it only once the new version is out to everyone on Google Play. 0 turns the check off. Computers have their own version numbers and ignore it.',
    defaultValue: 0,
    public: true,
    sensitive: true,
    consumedBy: 'Android app',
    parse: int(0, 2_000_000_000),
  } satisfies ConfigDefinition<number>,
  latest('desktop_latest_macos', 'Mac'),
  oldest('desktop_min_macos', 'Mac'),
  latest('desktop_latest_windows', 'Windows'),
  oldest('desktop_min_windows', 'Windows'),
  {
    key: 'remote_access_enabled',
    label: 'Remote access (kill switch)',
    description: 'When off, phones and computers are told remote access is paused. Use only for incidents.',
    defaultValue: true,
    public: true,
    sensitive: true,
    consumedBy: 'Android app, computer app (not released)',
    parse(value: unknown): boolean {
      if (typeof value !== 'boolean') throw new ConfigError('must be true or false');
      return value;
    },
  } satisfies ConfigDefinition<boolean>,
  {
    key: 'maintenance_banner',
    label: 'Maintenance banner',
    description: 'Short notice shown by clients. Empty hides it. Plain text, 280 characters max.',
    defaultValue: '',
    public: true,
    sensitive: false,
    consumedBy: 'Android app, computer app (not released)',
    parse(value: unknown): string {
      if (typeof value !== 'string') throw new ConfigError('must be text');
      const trimmed = value.trim();
      if (trimmed.length > 280) throw new ConfigError('must be 280 characters or fewer');
      if (/[<>]/.test(trimmed)) throw new ConfigError('must not contain < or >');
      return trimmed;
    },
  } satisfies ConfigDefinition<string>,
  {
    key: 'relay_probe_interval_minutes',
    label: 'Relay probe interval (minutes)',
    description:
      'How often the dashboard probes the Render relay. Every probe wakes a sleeping free instance, so short intervals keep it warm and use free instance hours.',
    defaultValue: 30,
    public: false,
    sensitive: false,
    consumedBy: 'control backend',
    parse(value: unknown): number {
      if (typeof value !== 'number' || !(PROBE_INTERVALS as readonly number[]).includes(value)) {
        throw new ConfigError(`must be one of ${PROBE_INTERVALS.join(', ')}`);
      }
      return value;
    },
  } satisfies ConfigDefinition<number>,
  {
    key: 'offline_alerts_enabled',
    label: 'Offline push alerts',
    description: 'Send "Your cloud is offline" to a phone the relay has seen offline for 10 minutes (at most once per outage and per 6 hours).',
    defaultValue: true,
    public: false,
    sensitive: false,
    consumedBy: 'control backend',
    parse(value: unknown): boolean {
      if (typeof value !== 'boolean') throw new ConfigError('must be true or false');
      return value;
    },
  } satisfies ConfigDefinition<boolean>,
  {
    key: 'play_announcements_enabled',
    label: 'Announce new versions',
    description: 'Three hours after a new version is rolled out to everyone on Google Play, notify phones on older versions once. Needs the Google Play sync.',
    defaultValue: true,
    public: false,
    sensitive: false,
    consumedBy: 'control backend',
    parse(value: unknown): boolean {
      if (typeof value !== 'boolean') throw new ConfigError('must be true or false');
      return value;
    },
  } satisfies ConfigDefinition<boolean>,
  {
    key: 'operator_alert_node',
    label: 'Phone for service alerts',
    description: 'Your own phone, by node ID. It gets a notification when the relay or the control API goes down or comes back, on new abuse reports, failed dashboard sign-ins and backend errors. Choose it on the Devices page; empty turns the alerts off.',
    defaultValue: '',
    public: false,
    sensitive: true,
    consumedBy: 'control backend',
    parse(value: unknown): string {
      if (typeof value !== 'string' || !/^([A-F0-9]{64})?$/.test(value)) throw new ConfigError('must be a node ID, or empty');
      return value;
    },
  } satisfies ConfigDefinition<string>,
  // Set on the Sign-ups page.
  {
    key: 'signup_mode',
    label: 'Sign-up links',
    description: 'collecting: people are only stored. early: they get the links of the Google Play test. launched: they get the Google Play link.',
    defaultValue: 'collecting',
    public: true,
    sensitive: true,
    consumedBy: 'website',
    parse(value: unknown): SignupMode {
      const mode = MODES.find((m) => m === value);
      if (!mode) throw new ConfigError(`must be one of ${MODES.join(', ')}`);
      return mode;
    },
  } satisfies ConfigDefinition<SignupMode>,
  {
    key: 'signup_group_link',
    label: 'Google Group link',
    description: 'Where people join before they can open the test.',
    defaultValue: '',
    public: false,
    sensitive: true,
    consumedBy: 'control backend',
    parse: linkOn('groups.google.com'),
  } satisfies ConfigDefinition<string>,
  {
    key: 'signup_test_link',
    label: 'Google Play test link',
    description: 'From Play Console, Closed testing, Testers. It is there once the test is published.',
    defaultValue: '',
    public: false,
    sensitive: true,
    consumedBy: 'control backend',
    parse: linkOn('play.google.com'),
  } satisfies ConfigDefinition<string>,
] as const;

export type ConfigKey = (typeof CONFIG_DEFINITIONS)[number]['key'];

export function definitionFor(key: string): ConfigDefinition<unknown> | undefined {
  return CONFIG_DEFINITIONS.find((d) => d.key === key) as ConfigDefinition<unknown> | undefined;
}

/** What one setting can't know by itself: nobody may be told to get a version that isn't there. */
export function checkTogether(key: string, value: unknown, current: Record<string, unknown>): void {
  const next: Record<string, unknown> = { ...current, [key]: value };
  if (key.startsWith('signup_') && next.signup_mode === 'early' && !(next.signup_group_link && next.signup_test_link)) {
    throw new ConfigError(key === 'signup_mode' ? 'need the group link and the test link first' : 'can’t be empty while the early links go out');
  }
  for (const system of ['macos', 'windows']) {
    if (key !== `desktop_latest_${system}` && key !== `desktop_min_${system}`) continue;
    const newest = String(next[`desktop_latest_${system}`]);
    const minimum = String(next[`desktop_min_${system}`]);
    if (minimum && (!newest || compareVersions(minimum, newest) > 0)) {
      throw new ConfigError(
        key.startsWith('desktop_min') ? `can't be newer than the newest version (${newest || 'not set'})` : `can't be older than the oldest version that may be used (${minimum})`,
      );
    }
  }
}

export async function readConfig(db: D1Database): Promise<Record<string, { value: unknown; updatedAt: number | null; updatedBy: string | null }>> {
  const rows = await db.prepare('SELECT key, value, updated_at, updated_by FROM config').all<{
    key: string;
    value: string;
    updated_at: number;
    updated_by: string | null;
  }>();
  const stored = new Map(rows.results.map((r) => [r.key, r]));
  const out: Record<string, { value: unknown; updatedAt: number | null; updatedBy: string | null }> = {};
  for (const def of CONFIG_DEFINITIONS) {
    const row = stored.get(def.key);
    let value: unknown = def.defaultValue;
    if (row) {
      try {
        value = (def as ConfigDefinition<unknown>).parse(JSON.parse(row.value));
      } catch {
        value = def.defaultValue;
      }
    }
    out[def.key] = { value, updatedAt: row?.updated_at ?? null, updatedBy: row?.updated_by ?? null };
  }
  return out;
}

export async function readPublicConfig(db: D1Database): Promise<Record<string, unknown>> {
  const all = await readConfig(db);
  const out: Record<string, unknown> = {};
  for (const def of CONFIG_DEFINITIONS) if (def.public) out[def.key] = all[def.key].value;
  return out;
}

export async function configValue<T>(db: D1Database, key: ConfigKey): Promise<T> {
  return (await readConfig(db))[key].value as T;
}
