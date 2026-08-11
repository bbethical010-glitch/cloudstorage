import React, { useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';

export const ShareModal: React.FC<{ 
  baseUrl: string; 
  path: string; 
  onClose: () => void; 
  getHeaders?: (extra?: Record<string,string>) => Record<string,string> 
}> = ({ baseUrl, path, onClose, getHeaders }) => {
  const [permission, setPermission] = useState<'read_only' | 'read_write'>('read_only');
  const [expiry, setExpiry] = useState(24);
  const [creating, setCreating] = useState(false);
  const [resultUrl, setResultUrl] = useState<string | null>(null);
  const [copied, setCopied] = useState(false);
  const copyTimeoutRef = React.useRef<ReturnType<typeof setTimeout> | null>(null);
  const [passwordProtected, setPasswordProtected] = useState(false);
  const [password, setPassword] = useState('');

  const create = async () => {
    setCreating(true);
    try {
      const body = JSON.stringify({ 
        path, 
        permission, 
        expiresInHours: expiry,
        ...(passwordProtected && password ? { password } : {})
      });
      const res = await consoleFetch(`${baseUrl}/api/shares`, { 
        method: 'POST', 
        headers: { 'Content-Type': 'application/json', ...(getHeaders ? getHeaders() : {}) }, 
        body 
      });
      const data = await res.json();
      if (!res.ok) throw new Error(data.error || `HTTP ${res.status}`);
      
      let finalShareUrl = data.shareUrl;
      if (!finalShareUrl || typeof finalShareUrl !== 'string' || finalShareUrl.includes('${')) {
        finalShareUrl = `${window.location.origin}/#/share/${data.token}`;
      }
      setResultUrl(finalShareUrl);
    } catch (e) {
      alert('Create failed: ' + String(e));
    } finally { 
      setCreating(false); 
    }
  };

  const copyToClipboard = () => {
    if (!resultUrl) return;
    navigator.clipboard.writeText(resultUrl);
    setCopied(true);
    if (copyTimeoutRef.current) clearTimeout(copyTimeoutRef.current);
    copyTimeoutRef.current = setTimeout(() => setCopied(false), 2000);
  };

  React.useEffect(() => {
    return () => {
      if (copyTimeoutRef.current) clearTimeout(copyTimeoutRef.current);
    };
  }, []);

  const filename = path.split('/').filter(Boolean).pop() || path || 'Root';

  return (
    <div className="fixed inset-0 bg-[var(--esc-ink)]/40 backdrop-blur-sm flex items-center justify-center z-50 p-4">
      <div className="esc-card w-full max-w-md shadow-2xl shadow-[var(--esc-ink)]/20">
        <div className="flex justify-between items-start mb-6">
          <div>
            <h2 style={{ fontFamily: 'var(--font-display)', fontSize: '32px', lineHeight: 1 }}>Share Access</h2>
            <p className="text-sm text-[var(--esc-muted)] mt-1 truncate max-w-[280px]" style={{ fontFamily: 'var(--font-mono)' }}>{path}</p>
          </div>
          <button onClick={onClose} className="esc-icon-button" aria-label="Close">✕</button>
        </div>

        {!resultUrl ? (
          <div className="space-y-6">
            <div>
              <label className="block text-xs font-semibold text-[var(--esc-muted)] uppercase tracking-widest mb-3">Permission Level</label>
              <div className="grid grid-cols-2 gap-3">
                <button
                  type="button"
                  onClick={() => setPermission('read_only')}
                  className={`esc-card p-3 text-left transition-colors ${permission === 'read_only' ? 'border-[var(--esc-primary)] bg-[var(--esc-primary)]/5' : 'hover:border-[var(--esc-primary)]/30'}`}
                >
                  <div className="font-semibold mb-1 text-sm">Read Only</div>
                  <div className="text-xs text-[var(--esc-muted)]">Users can view and download files.</div>
                </button>
                <button
                  type="button"
                  onClick={() => setPermission('read_write')}
                  className={`esc-card p-3 text-left transition-colors ${permission === 'read_write' ? 'border-[var(--esc-primary)] bg-[var(--esc-primary)]/5' : 'hover:border-[var(--esc-primary)]/30'}`}
                >
                  <div className="font-semibold mb-1 text-sm">Read & Write</div>
                  <div className="text-xs text-[var(--esc-muted)]">Users can upload and modify files.</div>
                </button>
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold text-[var(--esc-muted)] uppercase tracking-widest mb-2">Expiration</label>
              <select 
                value={expiry} 
                onChange={(e) => setExpiry(Number(e.target.value))} 
                className="esc-input w-full"
              >
                <option value={1}>1 hour</option>
                <option value={24}>24 hours</option>
                <option value={168}>7 days</option>
                <option value={720}>30 days</option>
              </select>
            </div>

            <div className="flex items-center justify-between py-2 border-t border-[var(--esc-divider)] pt-4">
              <div>
                <label className="block text-sm font-semibold">Password Protection</label>
                <p className="text-xs text-[var(--esc-muted)]">Require a password to access.</p>
              </div>
              <button
                role="switch" aria-checked={passwordProtected}
                className="relative inline-flex h-6 w-11 shrink-0 cursor-pointer rounded-full border-2 border-[var(--esc-border)] transition-colors"
                style={{ background: passwordProtected ? '#034f46' : '#e4e4d0' }}
                onClick={() => setPasswordProtected(!passwordProtected)}
              >
                <span className="pointer-events-none block h-4 w-4 rounded-full shadow-sm transition-transform" style={{ background: '#1a1a1a', transform: passwordProtected ? 'translateX(20px) translateY(1px)' : 'translateX(2px) translateY(1px)' }} />
              </button>
            </div>

            {passwordProtected && (
              <div className="animate-slide-down">
                <input 
                  type="password" 
                  placeholder="Set a password"
                  value={password}
                  onChange={(e) => setPassword(e.target.value)}
                  className="esc-input w-full" 
                />
              </div>
            )}

            <div className="flex justify-end gap-3 pt-4">
              <button onClick={onClose} className="esc-btn-ghost">Cancel</button>
              <button onClick={create} disabled={creating} className="esc-btn-primary min-w-[120px]">
                {creating ? 'Creating…' : 'Generate Link'}
              </button>
            </div>
          </div>
        ) : (
          <div className="space-y-6">
            <div className="esc-empty-state py-8">
              <div className="text-5xl mb-4">✨</div>
              <h3 className="esc-section-heading">Link Ready</h3>
              <p className="text-sm text-[var(--esc-muted)]">Anyone with this link can access the file based on the permissions set.</p>
            </div>

            <div>
              <label className="block text-xs font-semibold text-[var(--esc-muted)] uppercase tracking-widest mb-2">Share URL</label>
              <div className="flex gap-2">
                <input 
                  className="esc-input flex-1 esc-mono text-sm" 
                  value={resultUrl} 
                  readOnly 
                />
                <button onClick={copyToClipboard} className="esc-btn-secondary shrink-0">
                  {copied ? 'Copied!' : 'Copy Link'}
                </button>
              </div>
            </div>

            <div className="flex justify-end pt-4">
              <button onClick={onClose} className="esc-btn-primary w-full">Done</button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default ShareModal;
