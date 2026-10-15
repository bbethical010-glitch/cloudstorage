import React, { useEffect, useState } from 'react';
import { consoleFetch } from '../../../lib/apiUtils';
import ShareModal from './ShareModal';
import { usePermissions } from '../../../hooks/usePermissions';

export const ShareManager: React.FC<{ 
  baseUrl: string; 
  nodeId?: string;
  getHeaders?: (extra?: Record<string,string>) => Record<string,string> 
}> = ({ baseUrl, nodeId, getHeaders }) => {
  const [shares, setShares] = useState<Array<{token: string; path: string; shareUrl: string; permission: string; expiresAt: number; passwordProtected: boolean}>>([]);
  const [listError, setListError] = useState<string | null>(null);
  const [modalOpen, setModalOpen] = useState(false);
  const [targetPath, setTargetPath] = useState('/');
  const perms = usePermissions();

  const fetchList = async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/shares`, { headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      if (!Array.isArray(data.shares) || data.shares.some((share: any) => {
        if (typeof share.token !== 'string' || !/^[A-Za-z0-9_-]{43}$/.test(share.token) || typeof share.shareUrl !== 'string') return true;
        try {
          const url = new URL(share.shareUrl);
          const [path, query = ''] = url.hash.slice(1).split('?');
          const token = path.match(/^\/share\/([A-Za-z0-9_-]{43})$/)?.[1];
          const params = new URLSearchParams(query);
          const selected = params.getAll('nodeId').map(value => value.trim().toUpperCase());
          return !['http:', 'https:'].includes(url.protocol) || token !== share.token || params.getAll('v').length !== 1 || params.get('v') !== '1' ||
            selected.length !== 1 || !/^[A-F0-9]{64}$/.test(selected[0]) || (!!nodeId && selected[0] !== nodeId.trim().toUpperCase());
        } catch { return true; }
      })) throw new Error('Invalid share response');
      setShares(data.shares);
      setListError(null);
    } catch (e) {
      setListError(`Cannot load shares: ${e instanceof Error ? e.message : 'network unavailable'}`);
    }
  };

  useEffect(() => { 
    fetchList(); 
    const t = setInterval(fetchList, 10000); 
    return () => clearInterval(t); 
  }, [baseUrl, getHeaders, nodeId]);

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

  const copyShareUrl = async (shareUrl: string) => {
    try {
      const url = new URL(shareUrl);
      const [hashPath, hashQuery = ''] = url.hash.slice(1).split('?');
      const token = hashPath?.match(/^\/share\/([A-Za-z0-9_-]{43})$/)?.[1];
      const nodeIds = new URLSearchParams(hashQuery).getAll('nodeId').map(value => value.trim().toUpperCase());
      const versions = new URLSearchParams(hashQuery).getAll('v');
      if (!['http:', 'https:'].includes(url.protocol) || !token || nodeIds.length !== 1 || versions.length !== 1 || versions[0] !== '1' || !/^[A-F0-9]{64}$/.test(nodeIds[0]) || (nodeId && nodeIds[0] !== nodeId.trim().toUpperCase())) throw new Error('Invalid node-bound share link');
      await navigator.clipboard.writeText(url.toString());
      alert('Share URL copied to clipboard!');
    } catch (error) {
      alert(`Copy failed: ${error instanceof Error ? error.message : 'clipboard unavailable'}`);
    }
  };

  const truncate = (str: string, maxLen: number = 25) => {
    if (!str) return '';
    const name = str.split('/').filter(Boolean).pop() || str;
    return name.length > maxLen ? name.substring(0, maxLen - 3) + '...' : name;
  };

  const now = Date.now();
  const ONE_DAY = 24 * 60 * 60 * 1000;

  return (
    <div>
      <div className="flex items-center justify-between mb-6">
        <div>
          <p className="text-xs font-semibold uppercase tracking-widest text-[var(--esc-muted)] mb-1">Links</p>
          <h2 style={{ fontFamily: 'var(--font-display)', fontSize: '32px', lineHeight: 1.05 }}>Share Management</h2>
        </div>
        {perms.canCreateShareLink && (
          <button 
            onClick={() => { setTargetPath('/'); setModalOpen(true); }}
            className="esc-btn-primary"
          >
            + New Share Link
          </button>
        )}
      </div>

      <div className="grid gap-8 lg:grid-cols-2">
        <section>
          <h3 className="esc-section-heading mb-4">Your Shared Links</h3>
          <div className="space-y-4">
            {listError && <div role="alert">{listError}<button className="esc-btn-secondary ml-2" onClick={fetchList}>Retry</button></div>}
            {!listError && shares.length === 0 && (
              <div className="esc-empty-state">
                <div className="text-4xl">🔗</div>
                <h4 className="mt-2 font-semibold">No active shares</h4>
                <p className="text-sm text-[var(--esc-muted)]">Links you create will appear here.</p>
              </div>
            )}
            {shares.map((s) => {
              const isReadOnly = (s.permission || '').toLowerCase().includes('read_only') || (s.permission || '').toLowerCase().includes('viewer');
              const expiresAt = s.expiresAt ? new Date(s.expiresAt).getTime() : 0;
              const isExpired = expiresAt > 0 && expiresAt < now;
              const isExpiringSoon = expiresAt > 0 && expiresAt - now < ONE_DAY && !isExpired;
              
              return (
                <div key={s.token} className="esc-card flex flex-col gap-3 p-5 rounded-[24px]">
                  <div className="flex items-start justify-between gap-4">
                    <div className="min-w-0">
                      <div className="font-semibold truncate mb-1 text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-mono)' }} title={s.path}>
                        {s.path}
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={`esc-badge ${isReadOnly ? 'neutral' : 'warning'}`}>
                          {isReadOnly ? 'Can view & download' : 'Can add files'}
                        </span>
                        {expiresAt > 0 && (
                          <span className={`esc-badge ${isExpired ? 'error' : isExpiringSoon ? 'warning' : 'neutral'}`}>
                            {isExpired ? 'Expired' : isExpiringSoon ? 'Expiring Soon' : 'Active'}
                          </span>
                        )}
                        {s.passwordProtected && <span className="esc-badge neutral">Password protected</span>}
                      </div>
                    </div>
                  </div>
                  
                  <div className="flex items-center gap-2 mt-2 pt-3 border-t border-[var(--esc-divider)]">
                    <span className="text-xs truncate flex-1 text-[var(--esc-muted)]" style={{ fontFamily: 'var(--font-mono)' }}>
                      .../share/{s.token?.substring(0, 8)}
                    </span>
                    <button
                      onClick={() => copyShareUrl(s.shareUrl)}
                      className="esc-btn-secondary py-1.5 px-3 text-xs rounded-xl active:scale-[0.96] transition-transform"
                    >
                      Copy Link
                    </button>
                    {perms.canRevokeShareLink && (
                      <button
                        onClick={() => revoke(s.token, s.path)}
                        className="esc-btn-secondary py-1.5 px-3 text-xs rounded-xl bg-[var(--esc-error)] text-white border-[var(--esc-error)] hover:bg-[var(--esc-error)]/90 active:scale-[0.96] transition-transform"
                      >
                        Revoke
                      </button>
                    )}
                  </div>
                </div>
              );
            })}
          </div>
        </section>

        <section>
          <h3 className="esc-section-heading mb-4">Shared With Me</h3>
          <div className="esc-empty-state">
            <div className="text-4xl">📥</div>
            <h4 className="mt-2 font-semibold">Open a received share link</h4>
            <p className="text-sm text-[var(--esc-muted)]">Received links are not tracked in this list. Open the complete node-bound link from its sender.</p>
          </div>
        </section>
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
