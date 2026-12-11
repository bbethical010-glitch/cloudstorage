import { Hono } from 'hono';
import {
  generateAuthenticationOptions,
  generateRegistrationOptions,
  verifyAuthenticationResponse,
  verifyRegistrationResponse,
  type AuthenticationResponseJSON,
  type AuthenticatorTransport,
  type RegistrationResponseJSON,
} from '@simplewebauthn/server';
import { base64UrlToBytes, bytesToBase64Url, randomToken, sha256Hex, timingSafeEqual } from '../shared/crypto';
import { audit, rateLimit } from '../shared/store';
import { actorOf, apiError, readJson, requireSession, requireStepUp, type AdminApp, type AdminContext } from './context';
import { clearSessionCookie, createSession, revokeSession, sessionCookie, SESSION_ABSOLUTE_MS, STEPUP_WINDOW_MS } from './session';

const CHALLENGE_TTL_MS = 5 * 60 * 1000;
const RP_NAME = 'Easy Storage Cloud control';
const ADMIN_USER_ID = new TextEncoder().encode('easy-storage-cloud-owner');
const MIN_SETUP_TOKEN_LENGTH = 24;
const RATE_WINDOW_MS = 15 * 60 * 1000;

type Purpose = 'setup' | 'login' | 'stepup' | 'add_passkey';

interface CredentialRow {
  id: string;
  public_key: string;
  counter: number;
  transports: string | null;
  name: string;
  attachment: string | null;
}

/** Where the user wants the new passkey: on this computer (fingerprint) or on a phone / security key. */
type PasskeyKind = 'device' | 'phone';

function kindOf(value: unknown): PasskeyKind | undefined {
  return value === 'device' || value === 'phone' ? value : undefined;
}

async function storeChallenge(db: D1Database, purpose: Purpose, challenge: string, sessionHash: string | null): Promise<string> {
  const id = randomToken(18);
  const now = Date.now();
  await db.batch([
    db.prepare('DELETE FROM auth_challenges WHERE expires_at < ?1').bind(now),
    db
      .prepare('INSERT INTO auth_challenges (id, purpose, challenge, session_hash, expires_at) VALUES (?1, ?2, ?3, ?4, ?5)')
      .bind(id, purpose, challenge, sessionHash, now + CHALLENGE_TTL_MS),
  ]);
  return id;
}

/** Single use: the row is deleted as it is read. */
async function takeChallenge(db: D1Database, id: unknown, purpose: Purpose, sessionHash: string | null): Promise<string | null> {
  if (typeof id !== 'string' || id.length > 64) return null;
  const row = await db
    .prepare('DELETE FROM auth_challenges WHERE id = ?1 RETURNING purpose, challenge, session_hash, expires_at')
    .bind(id)
    .first<{ purpose: string; challenge: string; session_hash: string | null; expires_at: number }>();
  if (!row || row.purpose !== purpose || row.expires_at < Date.now()) return null;
  if ((row.session_hash ?? null) !== sessionHash) return null;
  return row.challenge;
}

async function devicePasskeyCount(db: D1Database): Promise<number> {
  const row = await db.prepare("SELECT COUNT(*) AS n FROM admin_credentials WHERE attachment = 'platform'").first<{ n: number }>();
  return row?.n ?? 0;
}

/** WebAuthn Level 3 hints; the browser library passes them straight through to the browser. */
function withHints<T extends object>(options: T, hints: string[]): T & { hints: string[] } {
  return { ...options, hints };
}

async function credentialCount(db: D1Database): Promise<number> {
  const row = await db.prepare('SELECT COUNT(*) AS n FROM admin_credentials').first<{ n: number }>();
  return row?.n ?? 0;
}

async function listCredentials(db: D1Database): Promise<CredentialRow[]> {
  const rows = await db.prepare('SELECT id, public_key, counter, transports, name, attachment FROM admin_credentials').all<CredentialRow>();
  return rows.results;
}

function transportsOf(row: CredentialRow): AuthenticatorTransport[] | undefined {
  if (!row.transports) return undefined;
  try {
    return JSON.parse(row.transports);
  } catch {
    return undefined;
  }
}

function cleanName(value: unknown): string | null {
  if (typeof value !== 'string') return null;
  const name = value.trim().replace(/\s+/g, ' ');
  if (name.length < 1 || name.length > 40 || /[<>"'`]/.test(name)) return null;
  return name;
}

async function setupState(c: AdminContext): Promise<{ available: boolean; reason: string | null }> {
  const token = c.env.ADMIN_SETUP_TOKEN;
  if ((await credentialCount(c.env.CONTROL_DB)) > 0) return { available: false, reason: 'already_enrolled' };
  if (!token) return { available: false, reason: 'setup_token_not_configured' };
  if (token.length < MIN_SETUP_TOKEN_LENGTH) return { available: false, reason: 'setup_token_too_short' };
  const consumed = await c.env.CONTROL_DB.prepare("SELECT value FROM admin_meta WHERE key = 'consumed_setup_token'").first<{ value: string }>();
  if (consumed && consumed.value === (await sha256Hex(token))) return { available: false, reason: 'setup_token_already_used' };
  return { available: true, reason: null };
}

async function checkSetupToken(c: AdminContext, provided: unknown): Promise<boolean> {
  const state = await setupState(c);
  if (!state.available || typeof provided !== 'string') return false;
  return timingSafeEqual(provided, c.env.ADMIN_SETUP_TOKEN ?? '');
}

async function limited(c: AdminContext, bucket: string, limit: number): Promise<boolean> {
  const key = `${bucket}:${c.get('ipHash') ?? 'unknown'}`;
  return !(await rateLimit(c.env.CONTROL_DB, key, limit, RATE_WINDOW_MS));
}

async function startSession(c: AdminContext, credentialId: string) {
  const { token } = await createSession(c.env.CONTROL_DB, credentialId, {
    userAgent: c.req.header('User-Agent') ?? null,
    ipHash: c.get('ipHash'),
  });
  c.header('Set-Cookie', sessionCookie(token, Math.floor(SESSION_ABSOLUTE_MS / 1000)));
}

async function registrationOptions(c: AdminContext, existing: CredentialRow[], kind?: PasskeyKind) {
  return generateRegistrationOptions({
    rpName: RP_NAME,
    rpID: c.env.RP_ID,
    userName: 'owner',
    userDisplayName: 'Easy Storage Cloud owner',
    userID: ADMIN_USER_ID,
    attestationType: 'none',
    excludeCredentials: existing.map((row) => ({ id: row.id, transports: transportsOf(row) })),
    authenticatorSelection: { residentKey: 'required', userVerification: 'required' },
    // 'device' → Touch ID / Windows Hello on this computer; 'phone' → QR code to a phone.
    preferredAuthenticatorType: kind === 'device' ? 'localDevice' : kind === 'phone' ? 'remoteDevice' : undefined,
  });
}

async function verifyRegistration(c: AdminContext, challenge: string, response: RegistrationResponseJSON) {
  const result = await verifyRegistrationResponse({
    response,
    expectedChallenge: challenge,
    expectedOrigin: c.env.RP_ORIGIN,
    expectedRPID: c.env.RP_ID,
    requireUserVerification: true,
  });
  if (!result.verified) throw new Error('registration not verified');
  return result.registrationInfo;
}

async function insertCredential(
  db: D1Database,
  info: Awaited<ReturnType<typeof verifyRegistration>>,
  name: string,
  attachment: unknown,
): Promise<string> {
  const { credential } = info;
  await db
    .prepare(
      `INSERT INTO admin_credentials (id, public_key, counter, transports, device_type, backed_up, name, created_at, attachment)
       VALUES (?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9)`,
    )
    .bind(
      credential.id,
      bytesToBase64Url(credential.publicKey),
      credential.counter,
      credential.transports ? JSON.stringify(credential.transports) : null,
      info.credentialDeviceType,
      info.credentialBackedUp ? 1 : 0,
      name,
      Date.now(),
      attachment === 'platform' || attachment === 'cross-platform' ? attachment : null,
    )
    .run();
  return credential.id;
}

async function verifyAssertion(
  c: AdminContext,
  challenge: string,
  response: AuthenticationResponseJSON,
  allowed?: Set<string>,
): Promise<CredentialRow> {
  if (!response || typeof response.id !== 'string') throw new Error('bad response');
  if (allowed && !allowed.has(response.id)) throw new Error('credential not allowed');
  const row = await c.env.CONTROL_DB.prepare('SELECT id, public_key, counter, transports, name, attachment FROM admin_credentials WHERE id = ?1')
    .bind(response.id)
    .first<CredentialRow>();
  if (!row) throw new Error('unknown credential');
  const result = await verifyAuthenticationResponse({
    response,
    expectedChallenge: challenge,
    expectedOrigin: c.env.RP_ORIGIN,
    expectedRPID: c.env.RP_ID,
    requireUserVerification: true,
    credential: {
      id: row.id,
      publicKey: base64UrlToBytes(row.public_key) as Uint8Array<ArrayBuffer>,
      counter: row.counter,
      transports: transportsOf(row),
    },
  });
  if (!result.verified) throw new Error('assertion not verified');
  await c.env.CONTROL_DB.prepare('UPDATE admin_credentials SET counter = ?1, last_used_at = ?2 WHERE id = ?3')
    .bind(result.authenticationInfo.newCounter, Date.now(), row.id)
    .run();
  return row;
}

export const authRoutes = new Hono<AdminApp>();

authRoutes.get('/state', async (c) => {
  const session = c.get('session');
  const enrolled = (await credentialCount(c.env.CONTROL_DB)) > 0;
  const setup = await setupState(c);
  return c.json({
    enrolled,
    devicePasskeys: await devicePasskeyCount(c.env.CONTROL_DB),
    setupAvailable: setup.available,
    setupBlockedReason: setup.reason,
    rpId: c.env.RP_ID,
    accessEnforced: Boolean(c.env.ACCESS_TEAM_DOMAIN && c.env.ACCESS_AUD),
    accessEmail: c.get('accessEmail'),
    session: session
      ? {
          passkeyName: session.passkeyName,
          createdAt: session.createdAt,
          expiresAt: session.expiresAt,
          idleExpiresAt: session.idleExpiresAt,
          stepUpValidUntil: session.stepupAt ? session.stepupAt + STEPUP_WINDOW_MS : null,
        }
      : null,
  });
});

// ── First passkey (setup token) ─────────────────────────────────────────────
authRoutes.post('/setup/options', async (c) => {
  if (await limited(c, 'setup', 5)) return apiError(c, 429, 'rate_limited', 'Too many attempts. Wait 15 minutes.');
  const body = await readJson<{ setupToken?: unknown; name?: unknown; kind?: unknown }>(c);
  const name = cleanName(body?.name);
  if (!name) return apiError(c, 400, 'invalid_name', 'Give the passkey a name of 1–40 characters.');
  if (!(await checkSetupToken(c, body?.setupToken))) {
    await audit(c.env.CONTROL_DB, { actor: null, action: 'auth.setup', outcome: 'denied', ipHash: c.get('ipHash'), detail: 'bad or unavailable setup token' });
    return apiError(c, 403, 'setup_denied', 'Setup is not available with that token.');
  }
  const options = await registrationOptions(c, [], kindOf(body?.kind));
  const challengeId = await storeChallenge(c.env.CONTROL_DB, 'setup', options.challenge, null);
  return c.json({ challengeId, options });
});

authRoutes.post('/setup/verify', async (c) => {
  if (await limited(c, 'setup', 5)) return apiError(c, 429, 'rate_limited', 'Too many attempts. Wait 15 minutes.');
  const body = await readJson<{ challengeId?: unknown; setupToken?: unknown; name?: unknown; response?: RegistrationResponseJSON }>(c);
  const name = cleanName(body?.name);
  const challenge = await takeChallenge(c.env.CONTROL_DB, body?.challengeId, 'setup', null);
  if (!name || !challenge || !body?.response) return apiError(c, 400, 'invalid_request');
  if (!(await checkSetupToken(c, body.setupToken))) return apiError(c, 403, 'setup_denied', 'Setup is not available with that token.');
  try {
    const info = await verifyRegistration(c, challenge, body.response);
    const credentialId = await insertCredential(c.env.CONTROL_DB, info, name, body.response.authenticatorAttachment);
    const now = Date.now();
    await c.env.CONTROL_DB.prepare(
      "INSERT INTO admin_meta (key, value, updated_at) VALUES ('consumed_setup_token', ?1, ?2) ON CONFLICT(key) DO UPDATE SET value = ?1, updated_at = ?2",
    )
      .bind(await sha256Hex(c.env.ADMIN_SETUP_TOKEN ?? ''), now)
      .run();
    await startSession(c, credentialId);
    await audit(c.env.CONTROL_DB, { actor: `passkey:${name}`, action: 'auth.setup', outcome: 'ok', ipHash: c.get('ipHash'), detail: 'first passkey enrolled' });
    return c.json({ ok: true });
  } catch (error) {
    await audit(c.env.CONTROL_DB, { actor: null, action: 'auth.setup', outcome: 'failed', ipHash: c.get('ipHash'), detail: String(error).slice(0, 200) });
    return apiError(c, 400, 'registration_failed', 'The passkey could not be verified.');
  }
});

// ── Sign in ─────────────────────────────────────────────────────────────────
authRoutes.post('/login/options', async (c) => {
  if (await limited(c, 'login', 30)) return apiError(c, 429, 'rate_limited', 'Too many attempts. Wait 15 minutes.');
  if ((await credentialCount(c.env.CONTROL_DB)) === 0) return apiError(c, 409, 'not_enrolled');
  const body = await readJson<{ mode?: unknown }>(c);
  if (body?.mode === 'device') {
    // Fingerprint sign-in: only passkeys saved on a computer, so the browser goes straight to
    // Touch ID / Windows Hello instead of offering a QR code for a phone.
    const device = (await listCredentials(c.env.CONTROL_DB)).filter((row) => row.attachment === 'platform');
    if (device.length === 0) return apiError(c, 409, 'no_device_passkey', 'No fingerprint passkey is saved yet. Sign in with your phone, then add this computer under Passkeys & sessions.');
    const options = await generateAuthenticationOptions({
      rpID: c.env.RP_ID,
      userVerification: 'required',
      allowCredentials: device.map((row) => ({ id: row.id, transports: ['internal'] })),
    });
    const challengeId = await storeChallenge(c.env.CONTROL_DB, 'login', options.challenge, null);
    return c.json({ challengeId, options: withHints(options, ['client-device']) });
  }
  const options = await generateAuthenticationOptions({ rpID: c.env.RP_ID, userVerification: 'required' });
  const challengeId = await storeChallenge(c.env.CONTROL_DB, 'login', options.challenge, null);
  return c.json({ challengeId, options: body?.mode === 'phone' ? withHints(options, ['hybrid']) : options });
});

authRoutes.post('/login/verify', async (c) => {
  if (await limited(c, 'login_verify', 10)) return apiError(c, 429, 'rate_limited', 'Too many attempts. Wait 15 minutes.');
  const body = await readJson<{ challengeId?: unknown; response?: AuthenticationResponseJSON }>(c);
  const challenge = await takeChallenge(c.env.CONTROL_DB, body?.challengeId, 'login', null);
  if (!challenge || !body?.response) return apiError(c, 400, 'invalid_request');
  try {
    const row = await verifyAssertion(c, challenge, body.response);
    await startSession(c, row.id);
    await audit(c.env.CONTROL_DB, { actor: `passkey:${row.name}`, action: 'auth.login', outcome: 'ok', ipHash: c.get('ipHash') });
    return c.json({ ok: true });
  } catch (error) {
    await audit(c.env.CONTROL_DB, { actor: null, action: 'auth.login', outcome: 'failed', ipHash: c.get('ipHash'), detail: String(error).slice(0, 200) });
    return apiError(c, 401, 'login_failed', 'That passkey could not be verified.');
  }
});

authRoutes.post('/logout', requireSession, async (c) => {
  const session = c.get('session')!;
  await revokeSession(c.env.CONTROL_DB, session.tokenHash);
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'auth.logout', outcome: 'ok', ipHash: c.get('ipHash') });
  c.header('Set-Cookie', clearSessionCookie());
  return c.json({ ok: true });
});

// ── Step-up (fresh passkey confirmation for sensitive actions) ──────────────
authRoutes.post('/stepup/options', requireSession, async (c) => {
  if (await limited(c, 'stepup', 20)) return apiError(c, 429, 'rate_limited');
  const session = c.get('session')!;
  const credentials = await listCredentials(c.env.CONTROL_DB);
  // Offer this computer's fingerprint first when one is enrolled; phones still work.
  const ordered = [...credentials].sort((a, b) => Number(b.attachment === 'platform') - Number(a.attachment === 'platform'));
  const options = await generateAuthenticationOptions({
    rpID: c.env.RP_ID,
    userVerification: 'required',
    allowCredentials: ordered.map((row) => ({ id: row.id, transports: transportsOf(row) })),
  });
  const challengeId = await storeChallenge(c.env.CONTROL_DB, 'stepup', options.challenge, session.tokenHash);
  const hasDevice = credentials.some((row) => row.attachment === 'platform');
  return c.json({ challengeId, options: hasDevice ? withHints(options, ['client-device']) : options });
});

authRoutes.post('/stepup/verify', requireSession, async (c) => {
  const session = c.get('session')!;
  const body = await readJson<{ challengeId?: unknown; response?: AuthenticationResponseJSON }>(c);
  const challenge = await takeChallenge(c.env.CONTROL_DB, body?.challengeId, 'stepup', session.tokenHash);
  if (!challenge || !body?.response) return apiError(c, 400, 'invalid_request');
  try {
    await verifyAssertion(c, challenge, body.response);
    await c.env.CONTROL_DB.prepare('UPDATE admin_sessions SET stepup_at = ?1 WHERE token_hash = ?2').bind(Date.now(), session.tokenHash).run();
    await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'auth.stepup', outcome: 'ok', ipHash: c.get('ipHash') });
    return c.json({ ok: true, validUntil: Date.now() + STEPUP_WINDOW_MS });
  } catch (error) {
    await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'auth.stepup', outcome: 'failed', ipHash: c.get('ipHash'), detail: String(error).slice(0, 200) });
    return apiError(c, 401, 'stepup_failed', 'That passkey could not be verified.');
  }
});

// ── Passkey management ──────────────────────────────────────────────────────
authRoutes.get('/passkeys', requireSession, async (c) => {
  const rows = await c.env.CONTROL_DB.prepare(
    'SELECT id, name, device_type, backed_up, created_at, last_used_at, attachment FROM admin_credentials ORDER BY created_at',
  ).all<{ id: string; name: string; device_type: string | null; backed_up: number; created_at: number; last_used_at: number | null; attachment: string | null }>();
  const current = c.get('session')!.credentialId;
  return c.json({
    passkeys: rows.results.map((r) => ({
      id: r.id,
      name: r.name,
      deviceType: r.device_type,
      backedUp: r.backed_up === 1,
      createdAt: r.created_at,
      lastUsedAt: r.last_used_at,
      attachment: r.attachment,
      current: r.id === current,
    })),
  });
});

authRoutes.post('/passkeys/options', requireStepUp, async (c) => {
  const session = c.get('session')!;
  const body = await readJson<{ kind?: unknown }>(c);
  const options = await registrationOptions(c, await listCredentials(c.env.CONTROL_DB), kindOf(body?.kind));
  const challengeId = await storeChallenge(c.env.CONTROL_DB, 'add_passkey', options.challenge, session.tokenHash);
  return c.json({ challengeId, options });
});

authRoutes.post('/passkeys/verify', requireStepUp, async (c) => {
  const session = c.get('session')!;
  const body = await readJson<{ challengeId?: unknown; name?: unknown; response?: RegistrationResponseJSON }>(c);
  const name = cleanName(body?.name);
  const challenge = await takeChallenge(c.env.CONTROL_DB, body?.challengeId, 'add_passkey', session.tokenHash);
  if (!name || !challenge || !body?.response) return apiError(c, 400, 'invalid_request');
  try {
    const info = await verifyRegistration(c, challenge, body.response);
    await insertCredential(c.env.CONTROL_DB, info, name, body.response.authenticatorAttachment);
    await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'passkey.add', target: name, outcome: 'ok', ipHash: c.get('ipHash') });
    return c.json({ ok: true });
  } catch (error) {
    await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'passkey.add', target: name, outcome: 'failed', ipHash: c.get('ipHash'), detail: String(error).slice(0, 200) });
    return apiError(c, 400, 'registration_failed', 'The passkey could not be verified.');
  }
});

authRoutes.delete('/passkeys/:id', requireStepUp, async (c) => {
  const id = c.req.param('id');
  const db = c.env.CONTROL_DB;
  if ((await credentialCount(db)) <= 1) return apiError(c, 409, 'last_passkey', 'Add another passkey before removing the last one.');
  const row = await db.prepare('SELECT name FROM admin_credentials WHERE id = ?1').bind(id).first<{ name: string }>();
  if (!row) return apiError(c, 404, 'not_found');
  const now = Date.now();
  await db.batch([
    db.prepare('DELETE FROM admin_credentials WHERE id = ?1').bind(id),
    db.prepare('UPDATE admin_sessions SET revoked_at = ?1 WHERE credential_id = ?2 AND revoked_at IS NULL').bind(now, id),
  ]);
  await audit(db, { actor: actorOf(c), action: 'passkey.remove', target: row.name, outcome: 'ok', ipHash: c.get('ipHash') });
  return c.json({ ok: true });
});

// ── Sessions ────────────────────────────────────────────────────────────────
authRoutes.get('/sessions', requireSession, async (c) => {
  const now = Date.now();
  const rows = await c.env.CONTROL_DB.prepare(
    `SELECT s.token_hash, s.created_at, s.last_seen_at, s.expires_at, s.user_agent, c.name AS passkey_name
     FROM admin_sessions s LEFT JOIN admin_credentials c ON c.id = s.credential_id
     WHERE s.revoked_at IS NULL AND s.expires_at > ?1 AND s.last_seen_at > ?2
     ORDER BY s.last_seen_at DESC LIMIT 50`,
  )
    .bind(now, now - 30 * 60 * 1000)
    .all<{ token_hash: string; created_at: number; last_seen_at: number; expires_at: number; user_agent: string | null; passkey_name: string | null }>();
  const current = c.get('session')!.tokenHash;
  return c.json({
    sessions: rows.results.map((r) => ({
      id: r.token_hash.slice(0, 16),
      createdAt: r.created_at,
      lastSeenAt: r.last_seen_at,
      expiresAt: r.expires_at,
      userAgent: r.user_agent,
      passkeyName: r.passkey_name,
      current: r.token_hash === current,
    })),
  });
});

authRoutes.post('/sessions/:id/revoke', requireSession, async (c) => {
  const id = c.req.param('id');
  if (!/^[0-9a-f]{16}$/.test(id)) return apiError(c, 400, 'invalid_request');
  const result = await c.env.CONTROL_DB.prepare(
    "UPDATE admin_sessions SET revoked_at = ?1 WHERE substr(token_hash, 1, 16) = ?2 AND revoked_at IS NULL",
  )
    .bind(Date.now(), id)
    .run();
  await audit(c.env.CONTROL_DB, { actor: actorOf(c), action: 'session.revoke', target: id, outcome: 'ok', ipHash: c.get('ipHash') });
  if (c.get('session')!.tokenHash.startsWith(id)) c.header('Set-Cookie', clearSessionCookie());
  return c.json({ ok: true, revoked: result.meta.changes ?? 0 });
});
