import React, { useEffect, useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';
import ShareModal from './ShareModal';
import { usePermissions } from '../../../hooks/usePermissions';

export const ShareManager: React.FC<{ 
  baseUrl: string; 
  getHeaders?: (extra?: Record<string,string>) => Record<string,string> 
}> = ({ baseUrl, getHeaders }) => {
  const [shares, setShares] = useState<any[]>([]);
  const [modalOpen, setModalOpen] = useState(false);
  const [targetPath, setTargetPath] = useState('/');
  const perms = usePermissions();

  const fetchList = async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/shares`, { headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) return;
      const data = await res.json();
      setShares(data.shares || []);
    } catch (e) {}
  };

  useEffect(() => { 
    fetchList(); 
    const t = setInterval(fetchList, 10000); 
    return () => clearInterval(t); 
  }, []);

  const revoke = async (token: string, path: string) => {
    if (!window.confirm(`Revoke share link for "${path}"?`)) return;
    try {
      const res = await consoleFetch(`${baseUrl}/api/shares/${token}`, { 
        method: 'DELETE', 
        headers: getHeaders ? getHeaders() : undefined 
      });
      if (!res.ok) {
        alert('Revoke failed: HTTP ' + res.status);
        return;
      }
      fetchList();
    } catch (e) {
      alert('Revoke failed: ' + String(e));
    }
  };

  const copyShareUrl = (token: string) => {
    const url = `${window.location.origin}/#/share/${token}`;
    navigator.clipboard.writeText(url);
    alert('Share URL copied to clipboard!');
  };

  const truncate = (str: string, maxLen: number = 25) => {
    if (!str) return '';
    const name = str.split('/').filter(Boolean).pop() || str;
    return name.length > maxLen ? name.substring(0, maxLen - 3) + '...' : name;
  };

  return (
    <div className="bg-surface rounded-xl p-3 border border-[#e0e0e0] shadow-sm mb-2">
      <div className="flex items-center justify-between pb-2 mb-2 border-b border-border">
        <h3 className="text-sm font-semibold text-foreground">Shared Links</h3>
        {perms.canCreateShareLink && (
          <button 
            onClick={() => { setTargetPath('/'); setModalOpen(true); }}
            className="px-2.5 py-1 bg-primary text-primary-foreground text-xs font-medium rounded-md hover:bg-primary/90 transition-colors"
          >
            + New Link
          </button>
        )}
      </div>

      <div className="space-y-2 text-xs">
        {shares.length === 0 && (
          <div className="text-xs text-muted-foreground py-2 text-center">No active shared links</div>
        )}
        {shares.map((s) => {
          const isReadOnly = (s.permission || '').toLowerCase().includes('read_only') || (s.permission || '').toLowerCase().includes('viewer');
          return (
            <div key={s.token || s.preview || s.path} className="flex items-center justify-between p-2 rounded-lg border border-border bg-surface-hover/40 gap-2">
              <div className="min-w-0 flex-1">
                <div className="font-medium text-foreground truncate" title={s.path}>
                  {truncate(s.path, 25)}
                </div>
                <div className="flex items-center gap-1.5 mt-1">
                  <span className={`px-1.5 py-0.5 rounded text-[10px] font-bold uppercase ${
                    isReadOnly 
                      ? 'bg-blue-500/10 text-blue-600 border border-blue-500/20' 
                      : 'bg-amber-500/10 text-amber-600 border border-amber-500/20'
                  }`}>
                    {isReadOnly ? 'READ_ONLY' : 'READ_WRITE'}
                  </span>
                  <span className="text-[10px] text-muted-foreground truncate">
                    Exp: {s.expiresAt ? new Date(s.expiresAt).toLocaleDateString() : '—'}
                  </span>
                  <span className="text-[10px] text-muted-foreground ml-auto shrink-0">
                    Views: {s.accessCount || 0}
                  </span>
                </div>
              </div>

              <div className="flex items-center gap-1 shrink-0">
                <button
                  onClick={() => copyShareUrl(s.token || s.preview)}
                  className="p-1 text-muted-foreground hover:text-primary rounded hover:bg-surface transition-colors"
                  title="Copy share link"
                >
                  <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                    <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M8 16H6a2 2 0 01-2-2V6a2 2 0 012-2h8a2 2 0 012 2v2m-6 12h8a2 2 0 002-2v-8a2 2 0 00-2-2h-8a2 2 0 00-2 2v8a2 2 0 002 2z" />
                  </svg>
                </button>
                {perms.canRevokeShareLink && (
                  <button
                    onClick={() => revoke(s.token || s.preview, s.path)}
                    className="p-1 text-muted-foreground hover:text-destructive rounded hover:bg-destructive/10 transition-colors"
                    title="Revoke link"
                  >
                    <svg className="w-4 h-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2} d="M19 7l-.867 12.142A2 2 0 0116.138 21H7.862a2 2 0 01-1.995-1.858L5 7m5 4v6m4-6v6m1-10V4a1 1 0 00-1-1h-4a1 1 0 00-1 1v3M4 7h16" />
                    </svg>
                  </button>
                )}
              </div>
            </div>
          );
        })}
      </div>

      {modalOpen && (
        <ShareModal 
          baseUrl={baseUrl} 
          path={targetPath} 
          onClose={() => { setModalOpen(false); fetchList(); }} 
          getHeaders={getHeaders} 
        />
      )}
    </div>
  );
};

export default ShareManager;
