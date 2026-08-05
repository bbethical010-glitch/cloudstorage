import React, { useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';

export const ShareModal: React.FC<{ baseUrl: string; path: string; onClose: () => void; getHeaders?: (extra?: Record<string,string>) => Record<string,string> }> = ({ baseUrl, path, onClose, getHeaders }) => {
  const [permission, setPermission] = useState<'read_only'|'read_write'>('read_only');
  const [expiry, setExpiry] = useState(24);
  const [creating, setCreating] = useState(false);
  const [result, setResult] = useState<{ token: string; shareUrl: string; expiresAt: number; permission: string } | null>(null);

  const create = async () => {
    setCreating(true);
    try {
      const body = JSON.stringify({ path, permission, expiresInHours: expiry });
      const res = await consoleFetch(`${baseUrl}/api/shares`, { method: 'POST', headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, body });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      // Sanitize server-provided shareUrl in case the origin header was malformed or contained template literals.
      let finalShareUrl = data.shareUrl;
      try {
        if (!finalShareUrl || typeof finalShareUrl !== 'string' || finalShareUrl.includes('${')) {
          // Fallback to constructing from window.location.origin and server token — this preserves the correct token but fixes broken base URL construction.
          finalShareUrl = `${window.location.origin}/#/share/${data.token}`;
        }
      } catch (e) {
        finalShareUrl = `${window.location.origin}/#/share/${data.token}`;
      }
      setResult({ token: data.token, shareUrl: finalShareUrl, expiresAt: data.expiresAt, permission: data.permission });
    } catch (e) {
      alert('Create failed: ' + String(e));
    } finally { setCreating(false); }
  };

  const revoke = async () => {
    if (!result) return;
    try {
      const res = await consoleFetch(`${baseUrl}/api/shares/${result.token}`, { method: 'DELETE', headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) throw new Error(`Failed (${res.status})`);
      setResult(null);
      onClose();
    } catch (e) {
      alert('Revoke failed: ' + String(e));
    }
  };

  return (
    <div className="fixed inset-0 bg-black/40 flex items-center justify-center z-50">
      <div className="bg-surface/90 backdrop-blur-md rounded-xl p-6 w-full max-w-md border border-divider">
        <h3 className="text-lg font-semibold mb-3">Share "{path.split('/').pop()}"</h3>
        {!result ? (
          <div className="space-y-3">
            <div>
              <label className="block text-sm text-muted-foreground mb-1">Permission</label>
              <select value={permission} onChange={(e) => setPermission(e.target.value as any)} className="input input-bordered w-full">
                <option value="read_only">Read Only</option>
                <option value="read_write">Read & Write</option>
              </select>
            </div>
            <div>
              <label className="block text-sm text-muted-foreground mb-1">Expires in</label>
              <select value={expiry} onChange={(e) => setExpiry(Number(e.target.value))} className="input input-bordered w-full">
                <option value={1}>1 hour</option>
                <option value={24}>24 hours</option>
                <option value={168}>7 days</option>
                <option value={720}>30 days</option>
              </select>
            </div>
            <div className="flex justify-end gap-2">
              <button onClick={onClose} className="btn btn-ghost">Cancel</button>
              <button onClick={create} className="btn btn-primary" disabled={creating}>Create Link</button>
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <div className="text-sm">Share URL</div>
            <div className="flex gap-2 items-center">
              <input className="input input-bordered flex-1" value={result.shareUrl} readOnly />
              <button className="btn btn-sm" onClick={() => { navigator.clipboard.writeText(result.shareUrl); }}>Copy</button>
            </div>
            <div className="text-xs text-muted-foreground">Expires: {new Date(result.expiresAt).toLocaleString()}</div>
            <div className="flex justify-end gap-2">
              <button onClick={revoke} className="btn btn-destructive">Revoke</button>
              <button onClick={onClose} className="btn btn-ghost">Close</button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default ShareModal;
