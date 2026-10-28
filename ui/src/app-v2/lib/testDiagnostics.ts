const MAX_ENTRIES = 100;
const TEST_LOG_QUERY = 'test-logs';
const SENSITIVE_KEY = /token|password|secret|authorization|credential|grant|cookie|body|bytes|content|uri|path|filename|share/i;
const SENSITIVE_VALUE = /(Bearer\s+)[^\s]+|(?:token|password|secret|credential|grant)\s*[:=]\s*[^\s,;]+/gi;

export interface TestDiagnosticEntry {
  timestamp: string;
  event: string;
  details?: Record<string, string>;
}

const entries: TestDiagnosticEntry[] = [];

function isLocalHost(hostname: string): boolean {
  return hostname === 'localhost' || hostname === '127.0.0.1' || hostname === '[::1]' || hostname === '::1';
}

/** Deliberately unavailable in production builds and on non-local hosts. */
export function isTestLogsEnabled(): boolean {
  if (typeof window === 'undefined' || !import.meta.env.DEV || !isLocalHost(window.location.hostname)) return false;
  return new URLSearchParams(window.location.search).get(TEST_LOG_QUERY) === '1';
}

function safeValue(key: string, value: unknown): string {
  if (SENSITIVE_KEY.test(key)) return '[redacted]';
  const normalized = String(value ?? '');
  return normalized.replace(SENSITIVE_VALUE, '$1[redacted]').slice(0, 240);
}

export function recordTestLog(event: string, values: Record<string, unknown> = {}): void {
  if (!isTestLogsEnabled()) return;
  const details = Object.fromEntries(Object.entries(values).map(([key, value]) => [key, safeValue(key, value)]));
  entries.push({ timestamp: new Date().toISOString(), event, ...(Object.keys(details).length ? { details } : {}) });
  if (entries.length > MAX_ENTRIES) entries.splice(0, entries.length - MAX_ENTRIES);
}

export function testLogReport(context: Record<string, unknown> = {}): string {
  const lines = [
    'WEB_CONSOLE_TEST_LOGS v1',
    `capturedAt=${new Date().toISOString()}`,
    ...Object.entries(context).map(([key, value]) => `${key}=${safeValue(key, value)}`),
    '',
    'events:',
    ...(entries.length === 0
      ? ['(none)']
      : entries.map(entry => `${entry.timestamp} ${entry.event}${entry.details ? ` ${JSON.stringify(entry.details)}` : ''}`)),
  ];
  return lines.join('\n');
}
