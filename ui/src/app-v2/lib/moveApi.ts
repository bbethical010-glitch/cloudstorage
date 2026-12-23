import { driveProblem } from '../../app/lib/driveProblems';
import { canonicalPath } from '../../app/lib/offline/OfflineContext';
import { BinError, fetchBin, type BinWork } from './binApi';

type Request = (path: string, init?: RequestInit) => Promise<Pick<Response, 'ok' | 'status' | 'json'>>;

/** Items asked for at once. An older phone app does the whole move inside one request, and the connection gives up on it after 20 s. */
const BATCH = 25;

export interface MoveResult {
  /** Storage-relative paths that are no longer where they were. */
  moved: Set<string>;
  /** Why the others stayed, where the phone said. */
  stayed: { name: string; reason: string }[];
}

const REASONS: Record<string, string> = {
  NAME_TAKEN: 'that folder already has something with this name',
  INTO_ITSELF: 'a folder can’t go inside itself',
  ALREADY_THERE: 'it is already there',
  NOT_FOUND: 'it isn’t there any more',
  MOVE_FAILED: 'your drive refused to move it',
};
const parentOf = (path: string) => path.split('/').slice(0, -1).join('/');
const nameOf = (path: string) => path.split('/').pop() ?? path;

/** What the phone said about one batch, or null when it didn't say (an older app answers a bare OK). */
function parseOutcome(value: unknown, batch: readonly string[]): { stayed: { path: string; reason: string }[] } | null {
  const body = value as { moved?: unknown; notMoved?: unknown; stayed?: unknown } | null;
  if (!body || !Number.isSafeInteger(body.moved) || !Number.isSafeInteger(body.notMoved) || !Array.isArray(body.stayed)) return null;
  const stayed = body.stayed.flatMap((item: any) => typeof item?.path === 'string' && typeof item?.name === 'string'
    ? [{ path: canonicalPath(item.path ? `${item.path}/${item.name}` : item.name), reason: String(item.reason) }] : []);
  // Counts and names must agree with what was asked, or the drive itself is looked at instead.
  if ((body.moved as number) + (body.notMoved as number) !== batch.length || stayed.length !== body.notMoved || stayed.some(item => !batch.includes(item.path))) return null;
  return { stayed };
}

function refusal(status: number, error?: string): Error {
  if (status === 403) return new Error('You’re not allowed to move that there. Nothing was moved.');
  if (status === 404) return new Error('The folder you chose, or one of these items, isn’t there any more. Nothing was moved. Refresh and try again.');
  const drive = driveProblem(error);
  if (drive) return new Error(drive.message);
  if (error === 'STORAGE_NOT_ANSWERING') return new Error('Your phone’s storage isn’t answering. Try again in a moment.');
  if (status === 502 || status === 503) return new Error('Your phone isn’t answering right now. Check the folder before trying again.');
  return new Error(`Couldn’t move that (error ${status}). Check the folder before trying again.`);
}

const pause = (ms: number) => new Promise<void>(done => setTimeout(done, ms));

/** Waits for a move the phone is still doing; null when nothing says how it went. */
async function follow(request: Request, matches: (work: BinWork) => boolean, abandoned: () => boolean): Promise<unknown> {
  const started = Date.now();
  let unknown = 0;
  for (let turn = 0; Date.now() - started < 30 * 60_000; turn++) {
    await pause(Math.min(8_000, 1_500 + turn * 250));
    if (abandoned()) throw new Error('You signed out before your phone finished.');
    let work: BinWork | undefined;
    try { work = (await fetchBin(request)).working?.filter(matches).at(-1); }
    catch (error) { if (!(error instanceof BinError) || error.kind === 'failed') continue; }
    if (work?.state === 'RUNNING') continue;
    if (work?.state === 'FAILED') throw new Error('Your phone couldn’t finish moving these. Refresh to see what moved.');
    if (work) { try { return JSON.parse(work.result ?? ''); } catch { return null; } }
    // An older app can't say how a move is going. It gets a little longer, then the drive itself is looked at.
    if (++unknown >= 5) return null;
  }
  return null;
}

/**
 * Moves [paths], all from one folder, into [destination] and says what really moved. [remaining] lists the paths still
 * in that folder: it settles what a phone app from before 2026-12-23 leaves unsaid, as it answers OK even for items it
 * could not move. Rejects only when nothing moved.
 */
export async function moveItems(request: Request, paths: readonly string[], destination: string, remaining: () => Promise<ReadonlySet<string>>,
  abandoned: () => boolean = () => false): Promise<MoveResult> {
  const sources = paths.map(path => canonicalPath(path));
  const target = canonicalPath(destination);
  const result: MoveResult = { moved: new Set(), stayed: [] };
  for (let start = 0; start < sources.length; start += BATCH) {
    const batch = sources.slice(start, start + BATCH);
    try {
      const response = await request('/api/bulk_action', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ action: 'move', destinationPath: target, items: batch.map(path => ({ path: parentOf(path), name: nameOf(path) })) }),
      });
      const body = await response.json().catch(() => null) as { working?: unknown; error?: string } | null;
      let answer: unknown = body;
      if (response.status === 202 && typeof body?.working === 'string') answer = await follow(request, work => work.id === body.working, abandoned);
      else if (response.status === 504) answer = await follow(request, work => work.action === 'move' && canonicalPath(work.path) === target, abandoned);
      else if (!response.ok) throw refusal(response.status, body?.error);
      const outcome = parseOutcome(answer, batch);
      const still = outcome ? new Set(outcome.stayed.map(item => item.path)) : await remaining();
      for (const path of batch) if (!still.has(path)) result.moved.add(path);
      if (outcome) result.stayed.push(...outcome.stayed.map(item => ({ name: nameOf(item.path), reason: REASONS[item.reason] ?? REASONS.MOVE_FAILED })));
      else result.stayed.push(...batch.filter(path => still.has(path)).map(path => ({ name: nameOf(path), reason: 'your phone didn’t move it. That folder may already have something with this name' })));
    } catch (error) {
      // What moved before the trouble has moved: say so rather than report a failure for all of it.
      if (result.moved.size === 0) throw error;
      const reason = error instanceof Error ? error.message : 'something went wrong';
      result.stayed.push(...sources.slice(start).map(path => ({ name: nameOf(path), reason })));
      return result;
    }
  }
  return result;
}

/** One line about the items that stayed, naming the first. */
export function describeStayed(stayed: MoveResult['stayed']): string {
  if (stayed.length === 0) return '';
  const [first] = stayed;
  const reason = first.reason.replace(/\.$/, '');
  return stayed.length === 1 ? `“${first.name}” stayed: ${reason}.` : `${stayed.length} stayed. “${first.name}”: ${reason}.`;
}
