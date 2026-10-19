import { useCallback, useEffect, useRef, useState } from 'react';
import { consoleFetch } from '../../app/lib/apiUtils';
import { lockVault } from '../../app/lib/crypto';
import { isValidNodeId } from '../../app/lib/endpointContract';
import { notifyRoleChanged } from '../../app/hooks/usePermissions';

interface Session {
  nodeId: string;
  token: string;
  role: string;
  permissions: string[];
}

function validPrincipal(data: any): boolean {
  return !!data && ['OWNER', 'MANAGER', 'EDITOR', 'VIEWER'].includes(data.role) &&
    typeof data.profileId === 'string' && data.profileId.length > 0 &&
    Array.isArray(data.permissions) && data.permissions.every((value: unknown) => typeof value === 'string');
}

/** Cached credentials are candidates, never authenticated UI state. */
export function useConsoleSession(rawNodeId: string, inviteCode = '') {
  const nodeId = isValidNodeId(rawNodeId) ? rawNodeId.trim().toUpperCase() : '';
  const [session, setSession] = useState<Session | null>(null);
  const [checking, setChecking] = useState(!!nodeId);
  const [ownerSetupRequired, setOwnerSetupRequired] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const route = useRef(nodeId);
  route.current = nodeId;
  const current = useRef(session);
  current.current = session;
  const lifetime = useRef(new AbortController());
  const generation = useRef(0);
  const loginPending = useRef(false);
  const redemptions = useRef(new Map<string, Promise<string>>());

  const clear = useCallback(() => {
    generation.current++;
    lifetime.current.abort();
    lifetime.current = new AbortController();
    current.current = null;
    setSession(null);
    lockVault();
    for (const key of ['node_session_token', 'cloud_storage_token', 'cloud_storage_android_token',
      'node_role', 'node_vault_role', 'node_username', 'offline_verified_context_v1']) sessionStorage.removeItem(key);
    notifyRoleChanged('VIEWER');
  }, []);

  const validate = useCallback(async (token: string, mine: number): Promise<void> => {
    const response = await fetch('/api/auth/me', {
      headers: { Authorization: `Bearer ${token}`, 'X-Node-Id': nodeId },
      credentials: 'omit', cache: 'no-store', signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(15_000)]),
    });
    if (!response.ok) throw new Error(`Session validation failed (HTTP ${response.status}). Sign in again.`);
    const data = await response.json();
    if (!validPrincipal(data)) throw new Error('The host returned invalid session permissions. Sign in again.');
    if (generation.current !== mine || route.current !== nodeId) return;
    const verified = { nodeId, token, role: data.role, permissions: data.permissions };
    sessionStorage.setItem('node_session_token', token);
    sessionStorage.setItem('node_username', data.displayName || data.username || '');
    notifyRoleChanged(data.role);
    current.current = verified;
    setSession(verified);
    setOwnerSetupRequired(false);
    setError(null);
  }, [nodeId]);

  const checkAuthStatus = useCallback(async () => {
    const mine = ++generation.current;
    current.current = null;
    setSession(null);
    setChecking(!!nodeId);
    setOwnerSetupRequired(false);
    setError(null);
    if (!nodeId) return;
    try {
      const token = sessionStorage.getItem('node_session_token');
      if (token) await validate(token, mine);
      else if (inviteCode) {
        if (!/^[A-Za-z0-9_-]{32}$/.test(inviteCode)) throw new Error('Invalid invite code. Open the original invite link from the host.');
        const key = `${nodeId}:${inviteCode}`;
        let redemption = redemptions.current.get(key);
        if (!redemption) {
          // Reuse a single exchange across React effect replay; a mutation must
          // never be retried automatically after an ambiguous network result.
          redemption = fetch('/api/auth/redeem-invite', {
            method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Node-Id': nodeId },
            body: JSON.stringify({ inviteCode, displayName: 'Guest' }), cache: 'no-store', credentials: 'omit',
            signal: AbortSignal.timeout(30_000),
          }).then(async response => {
            if (!response.ok) throw new Error(`Invite redemption failed (HTTP ${response.status}). Ask the host to check this invitation.`);
            const data = await response.json();
            if (typeof data.token !== 'string' || !data.token || data.token.length > 4096) throw new Error('The host did not issue a valid invite session.');
            return data.token;
          });
          redemptions.current.set(key, redemption);
        }
        const issued = await redemption;
        if (generation.current === mine && route.current === nodeId) await validate(issued, mine);
      }
      else {
        const response = await fetch('/api/auth/status', {
          headers: { 'X-Node-Id': nodeId }, cache: 'no-store', credentials: 'omit',
          signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(15_000)]),
        });
        if (!response.ok) throw new Error(`Host authentication unavailable (HTTP ${response.status}). Try again.`);
        const status = await response.json();
        if (generation.current === mine && route.current === nodeId) {
          setOwnerSetupRequired(status.ownerSetupRequired === true || status.hasAccount === false);
        }
      }
    } catch (failure) {
      if (generation.current === mine && route.current === nodeId) {
        clear();
        setChecking(false);
        setError(failure instanceof Error ? failure.message : 'Could not validate this session. Sign in again.');
      }
    } finally {
      if (generation.current === mine && route.current === nodeId) setChecking(false);
    }
  }, [nodeId, inviteCode, validate, clear]);

  useEffect(() => {
    lifetime.current = new AbortController();
    void checkAuthStatus();
    const expired = () => { clear(); setChecking(false); setError('Session expired. Sign in again.'); };
    window.addEventListener('session-expired', expired);
    return () => {
      generation.current++;
      lifetime.current.abort();
      current.current = null;
      window.removeEventListener('session-expired', expired);
    };
  }, [checkAuthStatus, clear]);

  const login = useCallback(async (username: string, password: string) => {
    if (!nodeId) throw new Error('Open the full node link from the Android host. A six-digit code is not a supported node identity.');
    if (!username.trim() || !password) throw new Error('Enter your host username and password.');
    if (loginPending.current) return;
    loginPending.current = true;
    clear();
    const mine = generation.current;
    try {
      const response = await fetch('/api/auth/verify', {
        method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Node-Id': nodeId },
        body: JSON.stringify({ username, password }), credentials: 'omit', cache: 'no-store',
        signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(30_000)]),
      });
      if (response.status === 423) {
        if (route.current === nodeId) setOwnerSetupRequired(true);
        throw new Error('Complete local owner setup on the Android host.');
      }
      if (!response.ok) throw new Error(`Authentication failed (HTTP ${response.status}). Check your credentials.`);
      const data = await response.json();
      if (typeof data.token !== 'string' || !data.token || data.token.length > 4096) throw new Error('The host did not issue a valid session.');
      if (generation.current === mine && route.current === nodeId) await validate(data.token, mine);
    } finally {
      loginPending.current = false;
    }
  }, [nodeId, clear, validate]);

  const request = useCallback(async (path: string, init: RequestInit = {}) => {
    const captured = session;
    const assertCurrent = () => {
      if (!captured || current.current !== captured || route.current !== captured.nodeId ||
          sessionStorage.getItem('node_session_token') !== captured.token) throw new Error('Session or node changed. Sign in again; this request was not retargeted.');
    };
    assertCurrent();
    const url = new URL(path, window.location.origin);
    if (url.origin !== window.location.origin || !url.pathname.startsWith('/api/')) throw new Error('Invalid host request destination.');
    const headers = new Headers(init.headers);
    headers.delete('X-Session-Token');
    headers.set('Authorization', `Bearer ${captured!.token}`);
    headers.set('X-Node-Id', captured!.nodeId);
    const signal = init.signal ? AbortSignal.any([init.signal, lifetime.current.signal]) : lifetime.current.signal;
    const response = await consoleFetch(url.toString(), { ...init, headers, signal, cache: 'no-store', credentials: 'omit' });
    assertCurrent();
    if (response.status === 401 || response.status === 410) {
      clear();
      setError('Session expired or revoked. Sign in again.');
      throw new Error('Session expired or revoked. Sign in again.');
    }
    return response;
  }, [session, clear]);

  const disconnect = useCallback(async () => {
    const captured = session;
    clear();
    if (!captured) return;
    try {
      const response = await fetch('/api/auth/logout', { method: 'POST', credentials: 'omit', cache: 'no-store',
        headers: { Authorization: `Bearer ${captured.token}`, 'X-Node-Id': captured.nodeId }, signal: AbortSignal.timeout(15_000) });
      if (!response.ok) throw new Error('Unconfirmed remote logout');
    } catch {
      if (route.current === captured.nodeId && !current.current) setError('Disconnected locally. Host-side logout was not confirmed; ask the host to revoke this session.');
    }
  }, [session, clear]);

  return { session: session?.nodeId === nodeId ? session : null, nodeId, checking,
    ownerSetupRequired, error, checkAuthStatus, login, request, disconnect };
}
