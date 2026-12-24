import { useCallback, useEffect, useRef, useState } from 'react';
import { consoleFetch } from '../../app/lib/apiUtils';
import type { ControllerFetchOptions } from '../../app/lib/p2p/TransportController';
import { lockVault } from '../../app/lib/crypto';
import { isValidNodeId } from '../../app/lib/endpointContract';
import { notifyRoleChanged } from '../../app/hooks/usePermissions';
import { NODE_NOT_FOUND, readUploadErrorCode } from '../../app/lib/upload/uploadErrors';
import { AuthFailure, authFetch, authFailure } from '../../app/lib/authFailure';

interface Session {
  nodeId: string;
  context: string;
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
  const context = JSON.stringify([nodeId, inviteCode]);
  const [session, setSession] = useState<Session | null>(null);
  const [checking, setChecking] = useState(!!nodeId);
  const [checkingContext, setCheckingContext] = useState(context);
  const [ownerSetupRequired, setOwnerSetupRequired] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [canRetryValidation, setCanRetryValidation] = useState(false);
  const route = useRef(context);
  route.current = context;
  const current = useRef(session);
  current.current = session;
  const lifetime = useRef(new AbortController());
  const generation = useRef(0);
  const loginPending = useRef(false);

  const clear = useCallback(() => {
    generation.current++;
    lifetime.current.abort();
    lifetime.current = new AbortController();
    current.current = null;
    setSession(null);
    setCanRetryValidation(false);
    lockVault();
    for (const key of ['node_session_token', 'cloud_storage_token', 'cloud_storage_android_token',
      'node_role', 'node_vault_role', 'node_username', 'node_session_context', 'offline_verified_context_v1']) sessionStorage.removeItem(key);
    notifyRoleChanged('VIEWER');
  }, []);

  const validate = useCallback(async (token: string, mine: number): Promise<void> => {
    const response = await authFetch('/api/auth/me', {
      headers: { Authorization: `Bearer ${token}`, 'X-Node-Id': nodeId },
      credentials: 'omit', cache: 'no-store', signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(15_000)]),
    });
    if (!response.ok) throw await authFailure(response);
    const data = await response.json();
    if (!validPrincipal(data)) throw new Error("Your cloud sent back a sign-in we couldn't read. Please sign in again.");
    if (generation.current !== mine || route.current !== context) return;
    const verified = { nodeId, context, token, role: data.role, permissions: data.permissions };
    sessionStorage.setItem('node_session_token', token);
    sessionStorage.setItem('node_session_context', context);
    sessionStorage.setItem('node_username', data.displayName || data.username || '');
    notifyRoleChanged(data.role);
    current.current = verified;
    setSession(verified);
    setCanRetryValidation(false);
    setOwnerSetupRequired(false);
    setError(null);
  }, [nodeId, context]);

  const checkAuthStatus = useCallback(async () => {
    setCheckingContext(context);
    const savedContext = sessionStorage.getItem('node_session_context');
    // A new invitation must not inherit the previous account/role. Older plain
    // console candidates can still be verified, but never on an invitation URL.
    if ((savedContext && savedContext !== context) || (inviteCode && savedContext !== context)) clear();
    const mine = ++generation.current;
    current.current = null;
    setSession(null);
    setChecking(!!nodeId);
    setOwnerSetupRequired(false);
    setError(null);
    if (!nodeId) return;
    const token = sessionStorage.getItem('node_session_token');
    try {
      if (token) await validate(token, mine);
      else if (inviteCode) {
        if (!/^[A-Za-z0-9_-]{32}$/.test(inviteCode)) throw new Error("This invite link isn't complete. Open the whole link you were sent.");
        // Invite links identify the node and invited role, but do not authenticate
        // the opener. The configured owner credentials are required at submit time.
      }
      else {
        const response = await authFetch('/api/auth/status', {
          headers: { 'X-Node-Id': nodeId }, cache: 'no-store', credentials: 'omit',
          signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(15_000)]),
        });
        if (!response.ok) throw await authFailure(response);
        const status = await response.json();
        if (generation.current === mine && route.current === context) {
          setOwnerSetupRequired(status.ownerSetupRequired === true || status.hasAccount === false);
        }
      }
    } catch (failure) {
      if (generation.current === mine && route.current === context) {
        clear();
        if (token && failure instanceof AuthFailure && failure.retryable) {
          // A candidate remains unauthenticated. Preserve it to retry the read,
          // not a single-use invite redemption or password mutation.
          sessionStorage.setItem('node_session_token', token);
          sessionStorage.setItem('node_session_context', context);
          setCanRetryValidation(true);
        }
        setChecking(false);
        setError(failure instanceof Error ? failure.message : 'Could not validate this session. Sign in again.');
      }
    } finally {
      if (generation.current === mine && route.current === context) setChecking(false);
    }
  }, [nodeId, inviteCode, context, validate, clear]);

  useEffect(() => {
    lifetime.current = new AbortController();
    void checkAuthStatus();
    const expired = () => { clear(); setChecking(false); setError('Your sign-in ended. Please sign in again.'); };
    window.addEventListener('session-expired', expired);
    return () => {
      generation.current++;
      lifetime.current.abort();
      current.current = null;
      window.removeEventListener('session-expired', expired);
    };
  }, [checkAuthStatus, clear]);

  const login = useCallback(async (username: string, password: string) => {
    if (!nodeId) throw new Error('Open the full link from your Enablit app.');
    if (!username.trim() || !password) throw new Error('Enter your username and password.');
    if (inviteCode && !/^[A-Za-z0-9_-]{32}$/.test(inviteCode)) throw new Error("This invite link isn't complete. Open the whole link you were sent.");
    if (loginPending.current) return;
    loginPending.current = true;
    clear();
    const mine = generation.current;
    try {
      const invite = Boolean(inviteCode);
      const response = await authFetch(invite ? '/api/auth/redeem-invite' : '/api/auth/verify', {
        method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Node-Id': nodeId },
        body: JSON.stringify(invite
          ? { inviteCode, displayName: 'Guest', username, password }
          : { username, password }), credentials: 'omit', cache: 'no-store',
        signal: AbortSignal.any([lifetime.current.signal, AbortSignal.timeout(30_000)]),
      });
      if (response.status === 423) {
        if (route.current === context) setOwnerSetupRequired(true);
        throw new Error('Finish setting up in the Enablit app first.');
      }
      if (!response.ok) throw await authFailure(response);
      const data = await response.json();
      if (typeof data.token !== 'string' || !data.token || data.token.length > 4096) throw new Error("Your cloud didn't confirm the sign-in. Try again.");
      if (generation.current === mine && route.current === context) {
        sessionStorage.setItem('node_session_token', data.token);
        sessionStorage.setItem('node_session_context', context);
        try { await validate(data.token, mine); }
        catch (failure) {
          if (generation.current === mine && route.current === context) {
            if (failure instanceof AuthFailure && failure.retryable) setCanRetryValidation(true);
            else clear();
          }
          throw failure;
        }
      }
    } finally {
      loginPending.current = false;
    }
  }, [nodeId, inviteCode, context, clear, validate]);

  const request = useCallback(async (path: string, init: ControllerFetchOptions = {}) => {
    const captured = session;
    const assertCurrent = () => {
      if (!captured || current.current !== captured || route.current !== captured.context ||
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
      setError('Your sign-in ended. Please sign in again.');
      throw new Error('Your sign-in ended. Please sign in again.');
    }
    // The relay doesn't know this cloud right now, so the cloud never saw the request. As a 404, pages would read it as the
    // cloud's own answer: "update the app", "that item is gone", "that link was already stopped".
    if (response.status === 404 && await readUploadErrorCode(response) === NODE_NOT_FOUND) {
      return new Response(response.body, { status: 503, headers: response.headers });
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
      if (route.current === captured.context && !current.current) setError("You're signed out here, but your cloud didn't confirm it. To end every sign-in, change your password in the Enablit app.");
    }
  }, [session, clear]);

  return { session: session?.context === context ? session : null, nodeId,
    checking: checking || checkingContext !== context,
    ownerSetupRequired, error, canRetryValidation, checkAuthStatus, login, request, disconnect };
}
