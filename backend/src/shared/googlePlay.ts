import { forgetGoogleToken, googleAccessToken, type ServiceAccount } from './googleAuth';

/**
 * Reads the production track from the Google Play Developer API. It only reads: the rollout share is available only
 * inside an "edit" (a draft of changes), so one is opened, read and deleted. Nothing here ever commits an edit.
 */
export const PLAY_SCOPE = 'https://www.googleapis.com/auth/androidpublisher';
const BASE = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications';

export type Lifecycle = 'draft' | 'not_sent' | 'in_review' | 'approved' | 'rejected' | 'queued' | 'published' | 'unknown';

export interface ListedRelease {
  versionCode: number;
  name: string | null;
  lifecycle: Lifecycle;
  severalVersions: boolean;
}

export interface TrackRelease {
  versionCode: number;
  status: 'draft' | 'inProgress' | 'halted' | 'completed' | 'unknown';
  userFraction: number | null;
}

/** Message is safe to show in the dashboard. */
export class PlayError extends Error {}

const LIFECYCLES: Record<string, Lifecycle> = {
  RELEASE_LIFECYCLE_STATE_DRAFT: 'draft',
  RELEASE_LIFECYCLE_STATE_NOT_SENT_FOR_REVIEW: 'not_sent',
  RELEASE_LIFECYCLE_STATE_IN_REVIEW: 'in_review',
  RELEASE_LIFECYCLE_STATE_APPROVED_NOT_PUBLISHED: 'approved',
  RELEASE_LIFECYCLE_STATE_NOT_APPROVED: 'rejected',
  RELEASE_LIFECYCLE_STATE_QUEUED: 'queued',
  RELEASE_LIFECYCLE_STATE_PUBLISHED: 'published',
};

/** Google sends version codes as numbers in one call and as text in the other. */
function versionCodes(values: unknown[]): number[] {
  return values.map(Number).filter((n) => Number.isInteger(n) && n > 0);
}

export class PlayClient {
  private readonly fetcher: typeof fetch;

  constructor(
    private readonly sa: ServiceAccount,
    private readonly packageName: string,
    fetcher: typeof fetch = fetch,
    private readonly now = Date.now(),
  ) {
    // Wrapped: Workers refuse the built-in fetch when it is called as another object's method.
    this.fetcher = (input, init) => fetcher(input, init);
  }

  private async request(what: string, method: 'GET' | 'POST' | 'DELETE', path: string): Promise<unknown> {
    for (let attempt = 0; ; attempt++) {
      let token: string;
      try {
        token = await googleAccessToken(this.sa, PLAY_SCOPE, this.fetcher, this.now);
      } catch (e) {
        throw new PlayError(`Google didn't accept the PLAY_SERVICE_ACCOUNT key (${e instanceof Error ? e.message : 'sign-in failed'}).`);
      }
      let res: Response;
      try {
        res = await this.fetcher(`${BASE}/${encodeURIComponent(this.packageName)}${path}`, {
          method,
          headers: { authorization: `Bearer ${token}`, ...(method === 'POST' ? { 'content-type': 'application/json' } : {}) },
          body: method === 'POST' ? '{}' : undefined,
          signal: AbortSignal.timeout(10_000),
        });
      } catch (e) {
        console.error(`PLAY_REQUEST_FAILED ${what}: ${e instanceof Error ? `${e.name} ${e.message}` : 'unknown'}`);
        throw new PlayError(`Google Play didn't answer while ${what}.`);
      }
      if (res.ok) {
        const text = await res.text();
        if (!text) return {};
        try {
          return JSON.parse(text);
        } catch {
          throw new PlayError(`Google Play sent an unreadable answer while ${what}.`);
        }
      }
      if (res.status === 401 && attempt === 0) {
        forgetGoogleToken(this.sa, PLAY_SCOPE);
        continue;
      }
      let reason = '';
      try {
        reason = String(((await res.json()) as { error?: { message?: unknown } }).error?.message ?? '').slice(0, 200);
      } catch {
        reason = '';
      }
      const hint =
        res.status === 401 || res.status === 403
          ? ' Check that this service account is invited in Play Console and the Play Developer API is on.'
          : res.status === 404
            ? ` Either ${this.packageName} isn't on Google Play yet, or this service account can't see it.`
            : '';
      throw new PlayError(`Google Play answered ${res.status} while ${what}.${hint}${reason ? ` Google says: ${reason}` : ''}`);
    }
  }

  async listReleases(): Promise<ListedRelease[]> {
    const json = (await this.request('listing releases', 'GET', '/tracks/production/releases')) as {
      releases?: { releaseName?: string; releaseLifecycleState?: string; activeArtifacts?: { versionCode?: unknown }[] }[];
    };
    return (json.releases ?? []).flatMap((r) => {
      const codes = versionCodes((r.activeArtifacts ?? []).map((a) => a.versionCode));
      if (!codes.length) return [];
      return {
        versionCode: Math.max(...codes),
        name: r.releaseName?.slice(0, 80) ?? null,
        lifecycle: LIFECYCLES[r.releaseLifecycleState ?? ''] ?? 'unknown',
        severalVersions: new Set(codes).size > 1,
      };
    });
  }

  /** How far each production release is rolled out. */
  async readTrack(): Promise<TrackRelease[]> {
    const edit = (await this.request('opening a temporary edit to read the rollout', 'POST', '/edits')) as { id?: string };
    if (!edit.id) throw new PlayError('Google Play gave no edit to read the rollout from.');
    const path = `/edits/${encodeURIComponent(edit.id)}`;
    try {
      const json = (await this.request('reading the rollout', 'GET', `${path}/tracks/production`)) as {
        releases?: { status?: string; userFraction?: number; versionCodes?: unknown[] }[];
      };
      return (json.releases ?? []).flatMap((r) => {
        const codes = versionCodes(r.versionCodes ?? []);
        if (!codes.length) return [];
        const status = r.status === 'draft' || r.status === 'inProgress' || r.status === 'halted' || r.status === 'completed' ? r.status : 'unknown';
        return { versionCode: Math.max(...codes), status, userFraction: typeof r.userFraction === 'number' ? r.userFraction : null } as TrackRelease;
      });
    } finally {
      // Left behind, it would simply expire.
      await this.request('closing the temporary edit', 'DELETE', path).catch(() => undefined);
    }
  }
}
