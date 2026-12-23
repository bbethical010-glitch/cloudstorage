import type { AdminEnv } from '../shared/env';

export interface Cached<T> {
  data: T | null;
  fetchedAt: number | null;
  error: string | null;
  configured: boolean;
}

async function cached<T>(db: D1Database, key: string, ttlMs: number, loader: () => Promise<T>, force = false): Promise<Cached<T>> {
  const now = Date.now();
  const row = await db.prepare('SELECT value, fetched_at, expires_at FROM cache WHERE key = ?1').bind(key).first<{
    value: string;
    fetched_at: number;
    expires_at: number;
  }>();
  if (row && !force && row.expires_at > now) {
    return { data: JSON.parse(row.value) as T, fetchedAt: row.fetched_at, error: null, configured: true };
  }
  try {
    const data = await loader();
    await db
      .prepare(
        'INSERT INTO cache (key, value, fetched_at, expires_at) VALUES (?1, ?2, ?3, ?4) ON CONFLICT(key) DO UPDATE SET value = ?2, fetched_at = ?3, expires_at = ?4',
      )
      .bind(key, JSON.stringify(data), now, now + ttlMs)
      .run();
    return { data, fetchedAt: now, error: null, configured: true };
  } catch (error) {
    // Serve stale data with the error rather than nothing.
    return {
      data: row ? (JSON.parse(row.value) as T) : null,
      fetchedAt: row?.fetched_at ?? null,
      error: error instanceof Error ? error.message : 'failed',
      configured: true,
    };
  }
}

// ── GitHub ──────────────────────────────────────────────────────────────────
export interface GithubSummary {
  workflows: { name: string; status: string; conclusion: string | null; branch: string; event: string; title: string; sha: string; createdAt: string; url: string }[];
  recentRuns: { name: string; conclusion: string | null; status: string; branch: string; createdAt: string; durationSec: number | null }[];
  pulls: { number: number; title: string; author: string; draft: boolean; createdAt: string; url: string }[];
  releases: { name: string; tag: string; publishedAt: string | null; prerelease: boolean; url: string }[];
  commits: { sha: string; message: string; author: string; date: string; url: string }[];
  defaultBranch: string;
}

async function gh<T>(env: AdminEnv, path: string): Promise<T> {
  const headers: Record<string, string> = {
    accept: 'application/vnd.github+json',
    'x-github-api-version': '2022-11-28',
    'user-agent': 'easy-storage-control',
  };
  if (env.GITHUB_TOKEN) headers.authorization = `Bearer ${env.GITHUB_TOKEN}`;
  const res = await fetch(`https://api.github.com/repos/${env.GITHUB_REPO}${path}`, { headers, signal: AbortSignal.timeout(10_000) });
  if (res.status === 404) throw new Error(env.GITHUB_TOKEN ? 'repository not found for this token' : 'repository is private: add GITHUB_TOKEN');
  if (res.status === 401) throw new Error('GITHUB_TOKEN was rejected');
  if (res.status === 403) throw new Error('GitHub rate limit or permission error');
  if (!res.ok) throw new Error(`GitHub ${res.status}`);
  return (await res.json()) as T;
}

export async function githubSummary(env: AdminEnv, force = false): Promise<Cached<GithubSummary>> {
  if (!env.GITHUB_REPO) return { data: null, fetchedAt: null, error: null, configured: false };
  return cached(env.CONTROL_DB, `github:${env.GITHUB_REPO}`, 5 * 60_000, async () => {
    type Run = { name: string; status: string; conclusion: string | null; head_branch: string; event: string; display_title: string; head_sha: string; created_at: string; updated_at: string; run_started_at?: string; html_url: string };
    const [repo, runs, pulls, releases] = await Promise.all([
      gh<{ default_branch: string }>(env, ''),
      gh<{ workflow_runs: Run[] }>(env, '/actions/runs?per_page=40'),
      gh<{ number: number; title: string; user: { login: string } | null; draft: boolean; created_at: string; html_url: string }[]>(env, '/pulls?state=open&per_page=20'),
      gh<{ name: string | null; tag_name: string; published_at: string | null; prerelease: boolean; html_url: string }[]>(env, '/releases?per_page=5'),
    ]);
    const commits = await gh<{ sha: string; commit: { message: string; author: { name: string; date: string } | null }; html_url: string }[]>(
      env,
      `/commits?per_page=8&sha=${encodeURIComponent(repo.default_branch)}`,
    );
    const latestByWorkflow = new Map<string, Run>();
    for (const run of runs.workflow_runs) if (!latestByWorkflow.has(run.name)) latestByWorkflow.set(run.name, run);
    return {
      defaultBranch: repo.default_branch,
      workflows: [...latestByWorkflow.values()].map((r) => ({
        name: r.name,
        status: r.status,
        conclusion: r.conclusion,
        branch: r.head_branch,
        event: r.event,
        title: r.display_title.slice(0, 120),
        sha: r.head_sha.slice(0, 7),
        createdAt: r.created_at,
        url: r.html_url,
      })),
      recentRuns: runs.workflow_runs.map((r) => {
        const start = Date.parse(r.run_started_at ?? r.created_at);
        const end = Date.parse(r.updated_at);
        return {
          name: r.name,
          conclusion: r.conclusion,
          status: r.status,
          branch: r.head_branch,
          createdAt: r.created_at,
          durationSec: r.status === 'completed' && end >= start ? Math.round((end - start) / 1000) : null,
        };
      }),
      pulls: pulls.map((p) => ({ number: p.number, title: p.title.slice(0, 160), author: p.user?.login ?? 'unknown', draft: p.draft, createdAt: p.created_at, url: p.html_url })),
      releases: releases.map((r) => ({ name: r.name ?? r.tag_name, tag: r.tag_name, publishedAt: r.published_at, prerelease: r.prerelease, url: r.html_url })),
      commits: commits.map((c) => ({
        sha: c.sha.slice(0, 7),
        message: c.commit.message.split('\n')[0].slice(0, 140),
        author: c.commit.author?.name ?? 'unknown',
        date: c.commit.author?.date ?? '',
        url: c.html_url,
      })),
    };
  }, force);
}

// ── Render ──────────────────────────────────────────────────────────────────
export interface RenderSummary {
  service: { name: string; suspended: string | null; plan: string | null; region: string | null; url: string | null; updatedAt: string | null };
  deploys: { id: string; status: string; trigger: string | null; commit: string | null; message: string | null; createdAt: string; finishedAt: string | null }[];
}

export async function renderSummary(env: AdminEnv, force = false): Promise<Cached<RenderSummary>> {
  if (!env.RENDER_API_KEY || !env.RENDER_SERVICE_ID) return { data: null, fetchedAt: null, error: null, configured: false };
  return cached(env.CONTROL_DB, `render:${env.RENDER_SERVICE_ID}`, 5 * 60_000, async () => {
    const headers = { accept: 'application/json', authorization: `Bearer ${env.RENDER_API_KEY}` };
    const id = encodeURIComponent(env.RENDER_SERVICE_ID!);
    const [serviceRes, deploysRes] = await Promise.all([
      fetch(`https://api.render.com/v1/services/${id}`, { headers, signal: AbortSignal.timeout(10_000) }),
      fetch(`https://api.render.com/v1/services/${id}/deploys?limit=10`, { headers, signal: AbortSignal.timeout(10_000) }),
    ]);
    if (serviceRes.status === 401) throw new Error('RENDER_API_KEY was rejected');
    if (!serviceRes.ok || !deploysRes.ok) throw new Error(`Render ${serviceRes.ok ? deploysRes.status : serviceRes.status}`);
    type ServiceJson = { name?: string; suspended?: string; updatedAt?: string; serviceDetails?: { plan?: string; region?: string; url?: string } };
    type DeployJson = { id: string; status: string; trigger?: string; commit?: { id?: string; message?: string }; createdAt: string; finishedAt?: string };
    const service = (await serviceRes.json()) as ServiceJson;
    const deploysRaw = (await deploysRes.json()) as Array<{ deploy?: DeployJson } & Partial<DeployJson>>;
    return {
      service: {
        name: service.name ?? 'relay',
        suspended: service.suspended ?? null,
        plan: service.serviceDetails?.plan ?? null,
        region: service.serviceDetails?.region ?? null,
        url: service.serviceDetails?.url ?? null,
        updatedAt: service.updatedAt ?? null,
      },
      deploys: deploysRaw
        .map((item) => (item.deploy ?? item) as DeployJson)
        .filter((d) => d && typeof d.id === 'string')
        .map((d) => ({
          id: d.id,
          status: d.status,
          trigger: d.trigger ?? null,
          commit: d.commit?.id?.slice(0, 7) ?? null,
          message: d.commit?.message?.split('\n')[0].slice(0, 140) ?? null,
          createdAt: d.createdAt,
          finishedAt: d.finishedAt ?? null,
        })),
    };
  }, force);
}

// ── Control API worker health (public endpoint, booleans only) ─────────────
export interface ApiHealth {
  ok: boolean;
  relayIngestConfigured: boolean;
  ipSaltConfigured: boolean;
  version: string | null;
}

function fetchApiHealth(env: AdminEnv): Promise<Response> {
  // Prefer the service binding: a Worker fetching another Worker's workers.dev URL gets a 404.
  const signal = AbortSignal.timeout(8_000);
  return env.CONTROL_API
    ? env.CONTROL_API.fetch('https://control-api.internal/v1/health', { signal })
    : fetch(`${env.API_BASE_URL.replace(/\/+$/, '')}/v1/health`, { signal });
}

/** Asked now, not from the cache. True as well when no control API is set up here, as in local development. */
export async function controlApiAnswers(env: AdminEnv): Promise<boolean> {
  if (!env.CONTROL_API && !env.API_BASE_URL) return true;
  return (await fetchApiHealth(env)).ok;
}

export async function apiHealth(env: AdminEnv): Promise<Cached<ApiHealth>> {
  if (!env.CONTROL_API && !env.API_BASE_URL) return { data: null, fetchedAt: null, error: null, configured: false };
  return cached(env.CONTROL_DB, 'api-health', 60_000, async () => {
    const res = await fetchApiHealth(env);
    if (!res.ok) throw new Error(`control API ${res.status}`);
    return (await res.json()) as ApiHealth;
  });
}
