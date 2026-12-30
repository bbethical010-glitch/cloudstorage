/**
 * Plain-language explanations for upload rejections from the relay or the Android host.
 * Every message about a fault ends with "(HTTP <status> · <code>)" so classifyRequestFailure can pick the
 * right error screen and support can still see the exact failure.
 */
import { driveProblem } from '../driveProblems';

export type UploadStage = 'init' | 'chunk' | 'complete';

/**
 * The relay's answer while it doesn't know this cloud. That is also what every cloud gets for one to two minutes after a
 * new relay goes live: Render sends visitors to the new one at once, but stops the old one, where the cloud is still
 * connected, only 60 to 90 seconds later (seen 2026-12-24). The request never reached the cloud.
 */
export const NODE_NOT_FOUND = 'NODE_NOT_FOUND';

const PHONE_GONE = new Set([NODE_NOT_FOUND, 'NODE_DISCONNECTED', 'NODE_UNREACHABLE', 'STREAM_REGISTRATION_LOST']);

/** The cloud can't be reached just now: nobody there has looked at the request, or the answer got lost. */
export function cloudIsAway(status: number, code: string | undefined): boolean {
  return status === 502 || status === 504 || PHONE_GONE.has(normalise(code) ?? '');
}

/** Reads the `error` code from a JSON error body without consuming the caller's response. */
export async function readUploadErrorCode(response: Response): Promise<string | undefined> {
  try {
    const body = await response.clone().json();
    const code = body && typeof body.error === 'string' ? body.error.trim() : '';
    return /^[A-Za-z0-9_.-]{1,64}$/.test(code) ? code : undefined;
  } catch {
    return undefined;
  }
}

function normalise(code: string | undefined): string | undefined {
  if (!code) return undefined;
  return code === 'node_disconnected' ? 'NODE_DISCONNECTED' : code;
}

function stageLabel(stage: UploadStage, chunkIndex?: number): string {
  if (stage === 'init') return 'starting the upload';
  if (stage === 'complete') return 'saving the finished file';
  return chunkIndex === undefined ? 'sending the file' : `sending part ${chunkIndex + 1}`;
}

export function describeUploadRejection(stage: UploadStage, status: number, rawCode?: string, chunkIndex?: number): string {
  const code = normalise(rawCode);
  const detail = `(HTTP ${status}${code ? ` · ${code}` : ''})`;
  const when = stageLabel(stage, chunkIndex);

  // The drive's own reasons share their HTTP statuses with others, so they come first.
  const drive = driveProblem(code);
  if (drive) return `${drive.message} ${detail}`;

  if ((code && PHONE_GONE.has(code)) || status === 502 || (status === 503 && code !== 'UPLOAD_STORAGE_UNAVAILABLE' && code !== 'RELAY_CAPACITY')) {
    return `Your cloud went offline while ${when}. The phone or computer it runs on may be asleep, out of signal, or the app was closed. Keep the app open, then try again. ${detail}`;
  }
  if (status === 504) {
    return `Your cloud did not answer in time while ${when}. Check that the app is running and connected, then try again. ${detail}`;
  }
  // An upload that began takes its parts until someone presses Stop there. (Up to 1.0.5 the apps say that with the same
  // code as a taken name; a name is only looked at in the beginning and at the end.)
  if (code === 'UPLOAD_STOPPED' || (stage === 'chunk' && code === 'UPLOAD_CONFLICT')) {
    return 'This upload was stopped on the device it goes to. Nothing was saved.';
  }
  if (code === 'UPLOAD_CONFLICT' || status === 409) {
    return `This upload conflicts with what is already on your drive: a file with this name already exists in the folder, or this exact upload already finished. Rename the file or check the folder before retrying. ${detail}`;
  }
  if (status === 413 || (code && code.endsWith('_TOO_LARGE'))) {
    return `The file is larger than your cloud accepts in one request. ${detail}`;
  }
  if (code === 'UPLOAD_STORAGE_UNAVAILABLE' || status === 507) {
    return `Your drive could not be written to. It may be full or unplugged, or Enablit may not be allowed to use it any more. ${detail}`;
  }
  if (status === 429 || code === 'UPLOAD_CAPACITY_REACHED' || code === 'RELAY_CAPACITY') {
    return `Your cloud is busy with other transfers. Wait a moment, then try again. ${detail}`;
  }
  if (status === 401 || status === 410) {
    return `Your session expired while ${when}. Sign in again, then retry. ${detail}`;
  }
  if (status === 403) {
    return `This session does not have permission to upload here, or the owner changed what you can open. ${detail}`;
  }
  if (status === 404 || code === 'UPLOAD_UNKNOWN') {
    return `Your cloud no longer has a record of this upload (it may have restarted). Start the upload again. ${detail}`;
  }
  if (status === 400) {
    return `Your cloud rejected the upload request as invalid. ${detail}`;
  }
  return `Your cloud could not complete ${when}. ${detail}`;
}
