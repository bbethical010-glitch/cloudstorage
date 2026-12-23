import { driveProblemIn } from '../../app/lib/driveProblems';

export type RequestStatus = 'idle' | 'loading' | 'success' | 'empty' | 'error' | 'offline' | 'expired' | 'disconnected';

export type RequestErrorKind =
  | 'authentication-expired'
  | 'phone-unavailable'
  | 'storage-disconnected'
  | 'permission-denied'
  | 'timed-out'
  | 'needs-review'
  | 'unsupported'
  | 'conflict'
  | 'too-large'
  | 'busy'
  | 'generic';

export interface RequestState<T> {
  status: RequestStatus;
  data?: T;
  path?: string;
  message?: string;
  errorKind?: RequestErrorKind;
}

export interface ClassifiedRequestFailure {
  status: Extract<RequestStatus, 'error' | 'offline' | 'expired' | 'disconnected'>;
  kind: RequestErrorKind;
  message: string;
}

interface FailureContext {
  connectionStatus?: string;
  online?: boolean;
}

function failureMessage(error: unknown, fallback: string): string {
  if (error instanceof Error && error.message.trim()) return error.message;
  if (typeof error === 'string' && error.trim()) return error;
  return fallback;
}

/** Map a production request failure to a user-actionable state without inventing success. */
export function classifyRequestFailure(error: unknown, context: FailureContext = {}): ClassifiedRequestFailure {
  const message = failureMessage(error, "Your cloud couldn't finish this. Try again.");
  const lower = message.toLowerCase();
  const online = context.online ?? (typeof navigator === 'undefined' ? true : navigator.onLine);

  const drive = driveProblemIn(message);
  if (drive) return { status: 'error', kind: drive.kind, message };

  // Exact phone/relay codes first (see app/lib/upload/uploadErrors.ts): they are more precise than wording.
  if (/\bUPLOAD_CONFLICT\b/.test(message) || /http\s*409\b/i.test(message)) {
    return { status: 'error', kind: 'conflict', message };
  }
  if (/_TOO_LARGE\b/.test(message) || /http\s*413\b/i.test(message)) {
    return { status: 'error', kind: 'too-large', message };
  }
  if (/\bUPLOAD_STORAGE_UNAVAILABLE\b/.test(message) || /http\s*507\b/i.test(message)) {
    return { status: 'error', kind: 'storage-disconnected', message };
  }
  if (/\b(UPLOAD_CAPACITY_REACHED|RELAY_CAPACITY)\b/.test(message) || /http\s*429\b/i.test(message)) {
    return { status: 'error', kind: 'busy', message };
  }
  // Plain 503s stay with the wording heuristics below (e.g. the storage endpoint's 503 means storage).
  if (/\b(NODE_NOT_FOUND|NODE_DISCONNECTED|NODE_UNREACHABLE|STREAM_REGISTRATION_LOST)\b/.test(message) || /http\s*502\b/i.test(message) || lower.includes('went offline')) {
    return { status: 'disconnected', kind: 'phone-unavailable', message };
  }
  if (lower.includes('session expired') || lower.includes('session revoked') || lower.includes('sign-in ended') || /http\s*(401|410)\b/i.test(message)) {
    return { status: 'expired', kind: 'authentication-expired', message };
  }
  if (lower.includes('permission') || lower.includes('denied') || /http\s*403\b/i.test(message)) {
    return { status: 'error', kind: 'permission-denied', message };
  }
  if (lower.includes('timeout') || lower.includes('timed out') || /http\s*(408|504)\b/i.test(message)) {
    return { status: 'error', kind: 'timed-out', message };
  }
  if (lower.includes('storage') && (lower.includes('disconnected') || lower.includes('unavailable') || lower.includes('revoked'))) {
    return { status: 'error', kind: 'storage-disconnected', message };
  }
  if (lower.includes("drive isn't answering")) {
    return { status: 'error', kind: 'storage-disconnected', message };
  }
  if (lower.includes('unsupported') || lower.includes('not integrated')) {
    return { status: 'error', kind: 'unsupported', message };
  }
  if (lower.includes('ambiguous') || lower.includes('needs review') || lower.includes('not confirmed')) {
    return { status: 'error', kind: 'needs-review', message };
  }
  if (!online) {
    return { status: 'offline', kind: 'phone-unavailable', message: 'This computer is offline. Reconnect to the internet, then try again.' };
  }
  if (context.connectionStatus === 'offline' || context.connectionStatus === 'failed' ||
      lower.includes('failed to fetch') || lower.includes('networkerror') || lower.includes('network error')) {
    return { status: 'disconnected', kind: 'phone-unavailable', message: "Can't reach your cloud. Make sure it's on and online, then try again." };
  }
  return { status: 'error', kind: 'generic', message };
}

/**
 * Low-level failures (a page that isn't JSON, such as a gateway error page while Enablit online wakes up, or the
 * browser's own network errors) become one plain sentence. Every other message is already written for people
 * and passes through unchanged.
 */
export function plainTransportError(message: string): string {
  if (/unexpected token|not valid json|json\.parse|unexpected end of json/i.test(message)) {
    return "Can't reach your cloud right now. If Enablit online is waking up, this takes up to a minute. Try again.";
  }
  if (/failed to fetch|networkerror|network error|load failed/i.test(message)) {
    return "Can't reach your cloud. Check this computer's internet, then try again.";
  }
  return message;
}

