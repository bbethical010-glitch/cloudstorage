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
            {shares.length === 0 && (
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
                <div key={s.token || s.preview || s.path} className="esc-card flex flex-col gap-3">
                  <div className="flex items-start justify-between gap-4">
                    <div className="min-w-0">
                      <div className="font-semibold truncate mb-1" style={{ fontFamily: 'var(--font-mono)' }} title={s.path}>
                        {s.path}
                      </div>
                      <div className="flex flex-wrap items-center gap-2">
                        <span className={`esc-badge ${isReadOnly ? 'neutral' : 'warning'}`}>
                          {isReadOnly ? 'READ ONLY' : 'READ & WRITE'}
                        </span>
                        {expiresAt > 0 && (
                          <span className={`esc-badge ${isExpired ? 'error' : isExpiringSoon ? 'warning' : 'neutral'}`}>
                            {isExpired ? 'Expired' : isExpiringSoon ? 'Expiring Soon' : 'Active'}
                          </span>
                        )}
                        <span className="esc-badge neutral bg-transparent border-[var(--esc-divider)]">
                          👀 {s.accessCount || 0} Views
                        </span>
                      </div>
                    </div>
                  </div>
                  
                  <div className="flex items-center gap-2 mt-2 pt-2 border-t border-[var(--esc-divider)]">
                    <span className="text-xs truncate flex-1 text-[var(--esc-muted)]" style={{ fontFamily: 'var(--font-mono)' }}>
                      .../share/{s.token?.substring(0, 8)}
                    </span>
                    <button
                      onClick={() => copyShareUrl(s.token || s.preview)}
                      className="esc-btn-secondary py-1 px-3 text-xs"
                    >
                      Copy Link
                    </button>
                    {perms.canRevokeShareLink && (
                      <button
                        onClick={() => revoke(s.token || s.preview, s.path)}
                        className="esc-btn-secondary py-1 px-3 text-xs bg-[#dc2626] text-white border-[#dc2626] hover:bg-[#b91c1c]"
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
            <h4 className="mt-2 font-semibold">Nothing shared with you</h4>
            <p className="text-sm text-[var(--esc-muted)]">Links others share with you will appear here.</p>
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
