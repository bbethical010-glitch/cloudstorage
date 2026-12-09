const NODE_ID = /^[A-Fa-f0-9]{64}$/;

/**
 * S17: the browser entry accepts what the Android app actually gives the owner - the console link
 * (`<relay>/node/<id>`), a `#/console/<id>` link, or the bare 64-hex node ID - and returns the
 * normalized node ID (uppercase, like the app's normalizeNodeId), or null. A target only selects a
 * node; signing in is still required. Only the ID is used, so a pasted link can never redirect the
 * browser to another site.
 */
export function parseConsoleTarget(raw: string): string | null {
  const value = raw.trim();
  if (!value) return null;
  if (NODE_ID.test(value)) return value.toUpperCase();
  let url: URL;
  try { url = new URL(value); } catch { return null; }
  if (url.protocol !== 'https:' && url.protocol !== 'http:') return null;
  const fromPath = url.pathname.match(/^\/node\/([A-Fa-f0-9]{64})\/?$/)?.[1];
  const fromHash = url.hash.match(/^#\/console\/([A-Fa-f0-9]{64})\/?$/)?.[1];
  const id = fromPath ?? fromHash;
  return id ? id.toUpperCase() : null;
}

export function consoleRouteFor(nodeId: string): string {
  return `#/console/${nodeId}`;
}
