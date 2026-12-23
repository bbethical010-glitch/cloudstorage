/**
 * Plain-language explanations for upload rejections from the relay or the Android host.
 * Every message ends with "(HTTP <status> · <code>)" so classifyRequestFailure can pick the
 * right error screen and support can still see the exact failure.
 */
import { driveProblem } from '../driveProblems';

export type UploadStage = 'init' | 'chunk' | 'complete';

const PHONE_GONE = new Set(['NODE_DISCONNECTED', 'NODE_UNREACHABLE', 'STREAM_REGISTRATION_LOST']);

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
    return `Your phone went offline while ${when}. It may be asleep, out of signal, or the app was closed. Keep the app open or plug the phone in, then try again. ${detail}`;
  }
  if (status === 504) {
    return `Your phone did not answer in time while ${when}. Check that the app is running and connected, then try again. ${detail}`;
  }
  if (code === 'UPLOAD_CONFLICT' || status === 409) {
    return `This upload conflicts with what is already on the phone: a file with this name already exists in the folder, or this exact upload already finished. Rename the file or check the folder before retrying. ${detail}`;
  }
  if (status === 413 || (code && code.endsWith('_TOO_LARGE'))) {
    return `The file is larger than the phone or relay accepts in one request. ${detail}`;
  }
  if (code === 'UPLOAD_STORAGE_UNAVAILABLE' || status === 507) {
    return `The phone's storage folder could not be written. It may be full, disconnected, or its access was revoked on the phone. ${detail}`;
  }
  if (status === 429 || code === 'UPLOAD_CAPACITY_REACHED' || code === 'RELAY_CAPACITY') {
    return `The phone or relay is busy with other transfers. Wait a moment, then try again. ${detail}`;
  }
  if (status === 401 || status === 410) {
    return `Your session expired while ${when}. Sign in again, then retry. ${detail}`;
  }
  if (status === 403) {
    return `This session does not have permission to upload here, or the folder access changed on the phone. ${detail}`;
  }
  if (status === 404 || code === 'UPLOAD_UNKNOWN') {
    return `The phone no longer has a record of this upload (it may have restarted). Start the upload again. ${detail}`;
  }
  if (status === 400) {
    return `The phone rejected the upload request as invalid. ${detail}`;
  }
  return `The phone could not complete ${when}. ${detail}`;
}
