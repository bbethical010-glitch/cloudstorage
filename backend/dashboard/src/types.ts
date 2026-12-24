export interface RelayStats {
  samples: number;
  uptime: number | null;
  latencyP50: number | null;
  latencyP95: number | null;
  coldStarts: number;
  restarts: number;
  failures: number;
  requests: number;
  streamedBytes: number;
  rejections: number;
  timeouts: number;
}

export interface Overview {
  generatedAt: number;
  relay: {
    status: 'ready' | 'degraded' | 'down' | 'unknown';
    latest: {
      at: number;
      ok: boolean;
      httpStatus: number | null;
      latencyMs: number | null;
      coldStart: boolean;
      ready: boolean | null;
      degradedReasons: string[];
      connectedNodes: number | null;
      connectedBrowsers: number | null;
      pendingRequests: number | null;
      activeStreams: number | null;
      error: string | null;
      trigger: string;
    } | null;
    probeIntervalMinutes: number;
    lastCronProbeAt: number | null;
    day: RelayStats;
    week: RelayStats;
  };
  fleet: { total: number; active24h: number; active7d: number; onlineNow: number; computers: number; belowMinVersion: number; minVersion: number; wired: boolean };
  push: { configured: boolean; tokens: number; sent24h: number; failed24h: number };
  security: { activeSessions: number; failedLogins24h: number; openAbuseReports: number; openProblems: number; activeBlocks: number; accessEnforced: boolean };
  config: { remoteAccessEnabled: boolean; maintenanceBanner: string };
  controlApi: { reachable: boolean; error: string | null; configured: boolean };
  /** From the relay's own `relay_turn_configured` at the newest probe; null before any probe with metrics. */
  turn: { configured: boolean | null; sampledAt: number | null };
  /** Bytes per route in the last 30 days, as phones and computers reported them. */
  traffic: { direct: number; turn: number; relay: number; devices: number };
  attention: { severity: 'critical' | 'warning' | 'info'; title: string; detail: string; href: string }[];
}

export interface RelaySeries {
  range: string;
  bucketMs: number;
  stats: RelayStats;
  points: { at: number; ok: boolean; latencyMs: number | null; coldStart: boolean; connectedNodes: number | null; connectedBrowsers: number | null; activeStreams: number | null }[];
  buckets: { at: number; requests: number; streamedBytes: number; rejections: number; timeouts: number; probes: number; failures: number }[];
  events: { at: number; kind: 'down' | 'restart' | 'cold_start' | 'degraded'; detail: string }[];
  relayBaseUrl: string;
}

export interface Cached<T> {
  data: T | null;
  fetchedAt: number | null;
  error: string | null;
  configured: boolean;
}

export interface ProjectData {
  repo: string;
  github: Cached<{
    workflows: { name: string; status: string; conclusion: string | null; branch: string; event: string; title: string; sha: string; createdAt: string; url: string }[];
    recentRuns: { name: string; conclusion: string | null; status: string; branch: string; createdAt: string; durationSec: number | null }[];
    pulls: { number: number; title: string; author: string; draft: boolean; createdAt: string; url: string }[];
    releases: { name: string; tag: string; publishedAt: string | null; prerelease: boolean; url: string }[];
    commits: { sha: string; message: string; author: string; date: string; url: string }[];
    defaultBranch: string;
  }>;
  render: Cached<{
    service: { name: string; suspended: string | null; plan: string | null; region: string | null; url: string | null; updatedAt: string | null };
    deploys: { id: string; status: string; trigger: string | null; commit: string | null; message: string | null; createdAt: string; finishedAt: string | null }[];
  }>;
}
