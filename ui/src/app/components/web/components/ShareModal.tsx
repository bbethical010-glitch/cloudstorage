import React, { useEffect, useRef, useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';

type Permission = 'READ_ONLY' | 'READ_WRITE';
type ShareResult = { shareUrl: string; permission: Permission; passwordProtected: boolean; expiresAt: number };

export const ShareModal: React.FC<{
  baseUrl: string;
  path: string;
  onClose: () => void;
  getHeaders?: (extra?: Record<string, string>) => Record<string, string>;
}> = ({ baseUrl, path, onClose, getHeaders }) => {
  const [permission, setPermission] = useState<Permission>('READ_ONLY');
  const [expiry, setExpiry] = useState(24);
  const [creating, setCreating] = useState(false);
  const [result, setResult] = useState<ShareResult | null>(null);
  const [copied, setCopied] = useState(false);
  const [passwordProtected, setPasswordProtected] = useState(false);
  const [password, setPassword] = useState('');
  const [error, setError] = useState('');
  const copyTimeoutRef = useRef<ReturnType<typeof setTimeout> | null>(null);
  const requestRef = useRef<AbortController | null>(null);
  const mounted = useRef(true);

  useEffect(() => {
    mounted.current = true;
    return () => {
      mounted.current = false;
      requestRef.current?.abort();
      if (copyTimeoutRef.current) clearTimeout(copyTimeoutRef.current);
    };
  }, []);

  const close = () => {
    requestRef.current?.abort();
    setPassword('');
    onClose();
  };

  const create = async () => {
    if (creating) return;
    setError('');
    if (passwordProtected && (!password.trim() || password.length < 8 || password.length > 1024)) {
      setError('A protected link requires a password of 8–1024 characters, not just whitespace.');
      return;
    }
    const controller = new AbortController();
    requestRef.current = controller;
    setCreating(true);
    try {
      const requestHeaders = new Headers(getHeaders ? getHeaders() : undefined);
      requestHeaders.set('Content-Type', 'application/json');
      const res = await consoleFetch(`${baseUrl}/api/shares`, {
        method: 'POST', headers: Object.fromEntries(requestHeaders.entries()), signal: controller.signal,
        body: JSON.stringify({ path, permission, expiresInHours: expiry, passwordProtected,
          ...(passwordProtected ? { password } : {}) }),
      });
      const data = await res.json();
      if (controller.signal.aborted || !mounted.current) return;
      if (!res.ok) {
        setError(res.status === 403 ? 'Your current session cannot create this share.'
          : res.status === 429 ? 'The host share limit has been reached. Revoke an old link or try later.'
            : `Create failed (HTTP ${res.status}). No link was confirmed.`);
        return;
      }
      // Never synthesize a successful URL from an absent/malformed response.
      const parsed = typeof data.shareUrl === 'string' ? new URL(data.shareUrl) : null;
      const hash = parsed?.hash.match(/^#\/share\/([A-Za-z0-9_-]{43})\?(.+)$/);
      const params = hash ? new URLSearchParams(hash[2]) : null;
      const nodes = params?.getAll('nodeId') || [];
      const selectedNode = requestHeaders.get('X-Node-Id');
      if (!parsed || !['http:', 'https:'].includes(parsed.protocol) || parsed.username || parsed.password ||
        typeof data.token !== 'string' || hash?.[1] !== data.token ||
        nodes.length !== 1 || params?.getAll('v').length !== 1 || params?.get('v') !== '1' || !/^[A-Fa-f0-9]{64}$/.test(nodes[0]) || (selectedNode && nodes[0] !== selectedNode) ||
        data.permission !== permission || data.passwordProtected !== passwordProtected ||
        !Number.isSafeInteger(data.expiresAt) || data.expiresAt <= Date.now()) {
        setError('The host did not return a valid share link with the requested protection and permissions.');
        return;
      }
      setPassword('');
      setResult({ shareUrl: parsed.href, permission: data.permission, passwordProtected: data.passwordProtected, expiresAt: data.expiresAt });
    } catch (failure) {
      if (!controller.signal.aborted && mounted.current) setError('The host did not return a valid share link. Please try again.');
    } finally {
      if (mounted.current) setCreating(false);
    }
  };

  const copyToClipboard = async () => {
    if (!result) return;
    try {
      await navigator.clipboard.writeText(result.shareUrl);
      if (!mounted.current) return;
      setCopied(true);
      if (copyTimeoutRef.current) clearTimeout(copyTimeoutRef.current);
      copyTimeoutRef.current = setTimeout(() => setCopied(false), 2000);
    } catch (failure) { setError('Clipboard unavailable. Select and copy the share URL below.'); }
  };

  return <div className="fixed inset-0 bg-[var(--esc-ink)]/40 backdrop-blur-sm flex items-center justify-center z-50 p-4">
    <section role="dialog" aria-modal="true" aria-labelledby="share-title" className="esc-card w-full max-w-md shadow-2xl">
      <div className="flex justify-between items-start mb-6">
        <div><h2 id="share-title" className="text-3xl">Share Access</h2><p className="text-sm mt-1 truncate max-w-[280px]">{path || '/'}</p></div>
        <button type="button" onClick={close} className="esc-icon-button" aria-label="Close">✕</button>
      </div>
      {error && <p role="alert" className="mb-4">{error}</p>}
      {!result ? <div className="space-y-6">
        <div><h3 className="text-sm font-semibold mb-3">Permission Level</h3>
          <div className="grid grid-cols-2 gap-3">
            <button type="button" disabled={creating} aria-pressed={permission === 'READ_ONLY'} onClick={() => setPermission('READ_ONLY')} className="esc-card p-3 text-left">
              <span className="block font-semibold">Read Only</span><span className="text-xs">View and download files.</span>
            </button>
            <button type="button" disabled={creating} aria-pressed={permission === 'READ_WRITE'} onClick={() => setPermission('READ_WRITE')} className="esc-card p-3 text-left">
              <span className="block font-semibold">Read &amp; Write</span><span className="text-xs">View, download and upload new files into shared folders.</span>
            </button>
          </div>
        </div>
        <div><label htmlFor="share-expiry" className="block text-sm font-semibold mb-2">Expiration</label>
          <select id="share-expiry" disabled={creating} value={expiry} onChange={event => setExpiry(Number(event.target.value))} className="esc-input w-full">
            <option value={1}>1 hour</option><option value={24}>24 hours</option><option value={168}>7 days</option><option value={720}>30 days</option>
          </select>
        </div>
        <div className="flex items-center justify-between border-t pt-4">
          <div><span id="password-protection-label" className="font-semibold">Password Protection</span><p className="text-xs">Require a password before listing, download or upload.</p></div>
          <button type="button" role="switch" aria-labelledby="password-protection-label" aria-checked={passwordProtected} disabled={creating}
            className="esc-btn-secondary" onClick={() => { setPasswordProtected(!passwordProtected); setPassword(''); setError(''); }}>
            {passwordProtected ? 'On' : 'Off'}
          </button>
        </div>
        {passwordProtected && <div><label htmlFor="create-share-password" className="block text-sm mb-2">Share password</label>
          <input id="create-share-password" type="password" autoComplete="new-password" maxLength={1024} value={password} disabled={creating}
            onChange={event => setPassword(event.target.value)} className="esc-input w-full" />
          <p className="text-xs mt-2">8–1024 characters. Send it to recipients separately from the link.</p>
        </div>}
        <div className="flex justify-end gap-3 pt-4"><button onClick={close} className="esc-btn-ghost">Cancel</button>
          <button onClick={create} disabled={creating} className="esc-btn-primary min-w-[120px]">{creating ? 'Creating…' : 'Generate Link'}</button>
        </div>
      </div> : <div className="space-y-6">
        <div className="py-6"><h3 className="esc-section-heading">Link Ready</h3>
          <p>{result.permission === 'READ_ONLY' ? 'Read only: view and download files.' : 'Read & upload: new files can be uploaded into shared folders.'}</p>
          <p>{result.passwordProtected ? 'Password required before accessing this link.' : 'No password: anyone with this link can access the shared scope.'}</p>
          <p className="text-sm mt-2">Expires {new Date(result.expiresAt).toLocaleString()}. Links are kept only while the host process remains alive; owner resets also revoke them.</p>
        </div>
        <div><label htmlFor="result-share-url" className="block text-sm font-semibold mb-2">Share URL</label>
          <div className="flex gap-2"><input id="result-share-url" className="esc-input flex-1 text-sm" value={result.shareUrl} readOnly />
            <button onClick={copyToClipboard} className="esc-btn-secondary">{copied ? 'Copied!' : 'Copy Link'}</button>
          </div>
        </div>
        <button onClick={close} className="esc-btn-primary w-full">Done</button>
      </div>}
    </section>
  </div>;
};

export default ShareModal;
