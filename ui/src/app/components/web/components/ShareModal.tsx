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

  const create = async () => {
    setCreating(true);
    try {
      const body = JSON.stringify({ path, permission, expiresInHours: expiry });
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
    setTimeout(() => setCopied(false), 2000);
  };

  const filename = path.split('/').filter(Boolean).pop() || path || 'Root';

  return (
    <div className="fixed inset-0 bg-black/40 backdrop-blur-xs flex items-center justify-center z-50 p-4">
      <div className="bg-surface rounded-xl p-6 w-full max-w-md border border-[#e0e0e0] shadow-lg">
        <div className="flex justify-between items-center mb-4 border-b border-divider pb-3">
          <h3 className="text-base font-semibold text-foreground truncate max-w-[280px]">
            Share "{filename}"
          </h3>
          <button onClick={onClose} className="text-muted-foreground hover:text-foreground text-sm font-medium">✕</button>
        </div>

        {!resultUrl ? (
          <div className="space-y-4">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-2">Permission</label>
              <div className="flex gap-4">
                <label className="flex items-center gap-2 text-sm cursor-pointer text-foreground">
                  <input
                    type="radio"
                    name="permission"
                    value="read_only"
                    checked={permission === 'read_only'}
                    onChange={() => setPermission('read_only')}
                    className="radio radio-primary radio-sm"
                  />
                  <span>Read Only</span>
                </label>
                <label className="flex items-center gap-2 text-sm cursor-pointer text-foreground">
                  <input
                    type="radio"
                    name="permission"
                    value="read_write"
                    checked={permission === 'read_write'}
                    onChange={() => setPermission('read_write')}
                    className="radio radio-primary radio-sm"
                  />
                  <span>Read and Write</span>
                </label>
              </div>
            </div>

            <div>
              <label className="block text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-1">Expiration</label>
              <select 
                value={expiry} 
                onChange={(e) => setExpiry(Number(e.target.value))} 
                className="w-full px-3 py-2 border border-border rounded-lg bg-surface text-sm focus:outline-none focus:border-primary"
              >
                <option value={1}>1 hour</option>
                <option value={24}>24 hours</option>
                <option value={168}>7 days</option>
                <option value={720}>30 days</option>
              </select>
            </div>

            <div className="flex justify-end gap-2 pt-2 border-t border-divider">
              <button onClick={onClose} className="px-4 py-2 text-sm font-medium text-muted-foreground hover:text-foreground transition-colors">
                Cancel
              </button>
              <button 
                onClick={create} 
                disabled={creating}
                className="px-4 py-2 text-sm font-medium bg-primary text-primary-foreground rounded-lg hover:bg-primary/90 transition-colors disabled:opacity-50"
              >
                {creating ? 'Creating…' : 'Create Share Link'}
              </button>
            </div>
          </div>
        ) : (
          <div className="space-y-4">
            <div>
              <label className="block text-xs font-semibold text-muted-foreground uppercase tracking-wider mb-1">Share URL</label>
              <div className="flex gap-2 items-center">
                <input 
                  className="w-full px-3 py-2 border border-border rounded-lg bg-surface-hover text-sm font-mono text-foreground focus:outline-none" 
                  value={resultUrl} 
                  readOnly 
                />
                <button 
                  onClick={copyToClipboard} 
                  className="px-4 py-2 bg-primary text-primary-foreground text-sm font-medium rounded-lg hover:bg-primary/90 transition-colors shrink-0"
                >
                  {copied ? 'Copied!' : 'Copy Link'}
                </button>
              </div>
            </div>
            <div className="flex justify-end pt-2 border-t border-divider">
              <button 
                onClick={onClose} 
                className="px-4 py-2 text-sm font-medium bg-surface-hover text-foreground border border-border rounded-lg hover:bg-surface transition-colors"
              >
                Close
              </button>
            </div>
          </div>
        )}
      </div>
    </div>
  );
};

export default ShareModal;
