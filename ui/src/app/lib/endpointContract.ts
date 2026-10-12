export const LOCAL_NODE_ORIGIN = 'http://127.0.0.1:8080';
export const NODE_ID_PATTERN = /^[a-f0-9]{64}$/i;

export function normalizeRelayBaseUrl(value: string): string {
  let normalized = value.trim();
  while (/^https:\/\/https:\/\//i.test(normalized)) normalized = normalized.slice(8);
  while (/^http:\/\/http:\/\//i.test(normalized)) normalized = normalized.slice(7);
  if (!normalized) return '';
  if (!/^https?:\/\//i.test(normalized)) normalized = `https://${normalized}`;
  return normalized.replace(/\/+$/, '');
}

export function isValidNodeId(value: string): boolean {
  return NODE_ID_PATTERN.test(value.trim());
}

export function isLocalDevelopmentRelayBaseUrl(value: string): boolean {
  const normalized = normalizeRelayBaseUrl(value);
  try {
    const host = new URL(normalized).hostname.toLowerCase();
    return ['127.0.0.1', 'localhost', '0.0.0.0', '::1'].includes(host);
  } catch {
    return false;
  }
}

export function isAllowedRelayBaseUrl(value: string): boolean {
  const normalized = normalizeRelayBaseUrl(value);
  try {
    const url = new URL(normalized);
    if (!url.hostname || url.username || url.password || url.search || url.hash) return false;
    return url.protocol === 'https:' || (url.protocol === 'http:' && isLocalDevelopmentRelayBaseUrl(normalized));
  } catch {
    return false;
  }
}

export function buildRelayNodeUrl(relayBaseUrl: string, nodeId: string): string {
  const normalized = normalizeRelayBaseUrl(relayBaseUrl);
  const normalizedNodeId = nodeId.trim().toUpperCase();
  if (!isAllowedRelayBaseUrl(normalized)) throw new Error('Relay endpoint is not allowed');
  if (!isValidNodeId(normalizedNodeId)) throw new Error('Invalid node identity');
  return `${normalized}/node/${normalizedNodeId}`;
}

export function toWebSocketUrl(relayBaseUrl: string): string {
  const normalized = normalizeRelayBaseUrl(relayBaseUrl);
  if (normalized.startsWith('https://')) return `wss://${normalized.slice('https://'.length)}`;
  if (normalized.startsWith('http://')) return `ws://${normalized.slice('http://'.length)}`;
  return '';
}
