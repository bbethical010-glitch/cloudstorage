import React, { useState, useEffect, useCallback } from 'react';
import { Share2, Copy, Check, Trash2, RefreshCw, AlertCircle, Link2 } from 'lucide-react';
import { Button } from '../../common/Button';
import { Card } from '../../common/Card';
import { RolePill } from '../../common/Badge';

interface ShareRecord {
  token: string;
  shareUrl: string;
  path: string;
  permission: string;
  passwordProtected?: boolean;
  expiresAt?: number;
}

interface ShareManagerProps {
  baseUrl?: string;
  getHeaders?: () => Record<string, string>;
}

export const ShareManager: React.FC<ShareManagerProps> = ({
  baseUrl = '',
  getHeaders = () => ({}),
}) => {
  const [shares, setShares] = useState<ShareRecord[]>([]);
  const [errorMsg, setErrorMsg] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);

  const fetchShares = useCallback(async () => {
    setIsLoading(true);
    setErrorMsg(null);
    try {
      const res = await fetch(`${baseUrl}/api/shares`, {
        headers: getHeaders(),
      });
      if (!res.ok) {
        throw new Error(`Failed to load shares (HTTP ${res.status})`);
      }
      const data = await res.json();
      setShares(data.shares || []);
    } catch (err: any) {
      setErrorMsg(err.message || 'Could not load shares');
    } finally {
      setIsLoading(false);
    }
  }, [baseUrl, getHeaders]);

  useEffect(() => {
    fetchShares();
  }, [fetchShares]);

  const handleCopy = async (url: string) => {
    try {
      await navigator.clipboard.writeText(url);
      window.alert('Share URL copied to clipboard!');
    } catch (err: any) {
      window.alert('Copy failed: ' + (err.message || 'clipboard denied'));
    }
  };

  const handleRevoke = async (token: string) => {
    try {
      const res = await fetch(`${baseUrl}/api/shares/${token}`, {
        method: 'DELETE',
        headers: getHeaders(),
      });
      if (res.ok) {
        setShares((prev) => prev.filter((s) => s.token !== token));
      } else {
        alert('Failed to revoke share');
      }
    } catch (err: any) {
      alert('Failed to revoke share: ' + err.message);
    }
  };

  return (
    <div style={{ display: 'flex', flexDirection: 'column', gap: '16px', maxWidth: '800px', margin: '0 auto', width: '100%' }}>
      <div style={{ display: 'flex', justifyContent: 'space-between', alignItems: 'center' }}>
        <h2 style={{ fontSize: '20px', fontWeight: 700, margin: 0, fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)" }}>
          Active Shared Links
        </h2>
        <Button variant="ghost" size="sm" icon={<RefreshCw size={16} />} onClick={fetchShares}>
          Refresh
        </Button>
      </div>

      {errorMsg && (
        <div
          role="alert"
          style={{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            backgroundColor: 'rgba(230, 57, 70, 0.1)',
            border: '1.5px solid rgba(230, 57, 70, 0.3)',
            borderRadius: 'var(--radius-sm, 8px)',
            padding: '12px 16px',
            color: 'var(--esc-alert-red, #E63946)',
            fontSize: '14px',
          }}
        >
          <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
            <AlertCircle size={18} />
            <span>{errorMsg}</span>
          </div>
          <button
            type="button"
            onClick={fetchShares}
            style={{
              background: 'none',
              border: 'none',
              color: 'var(--esc-alert-red, #E63946)',
              fontWeight: 700,
              cursor: 'pointer',
              textDecoration: 'underline',
            }}
          >
            Retry
          </button>
        </div>
      )}

      {!errorMsg && shares.length === 0 && !isLoading && (
        <Card padding="lg" radius="md">
          <div style={{ textAlign: 'center', padding: '24px 0', color: 'var(--esc-ink-muted, #6B7280)' }}>
            No active shares
          </div>
        </Card>
      )}

      {shares.map((share) => (
        <Card key={share.token} padding="md" radius="md">
          <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'space-between', flexWrap: 'wrap', gap: '12px' }}>
            <div style={{ display: 'flex', alignItems: 'center', gap: '12px' }}>
              <div
                style={{
                  width: '38px',
                  height: '38px',
                  borderRadius: '8px',
                  backgroundColor: 'var(--esc-ice-blue, #D9EAF7)',
                  color: 'var(--esc-midnight, #254B73)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                <Link2 size={18} />
              </div>
              <div>
                <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
                  <span style={{ fontWeight: 700, fontSize: '15px' }}>{share.path}</span>
                  <RolePill role={share.permission} />
                  {share.passwordProtected && (
                    <span style={{ fontSize: '12px', color: 'var(--esc-amber, #F2A541)', fontWeight: 600 }}>
                      Password protected
                    </span>
                  )}
                </div>
                <div style={{ fontSize: '13px', color: 'var(--esc-ink-muted, #6B7280)', wordBreak: 'break-all' }}>
                  {share.shareUrl}
                </div>
              </div>
            </div>

            <div style={{ display: 'flex', alignItems: 'center', gap: '8px' }}>
              <Button
                variant="outline"
                size="sm"
                icon={<Copy size={16} />}
                onClick={() => handleCopy(share.shareUrl)}
              >
                Copy Link
              </Button>
              <Button
                variant="ghost"
                size="sm"
                style={{ color: 'var(--esc-alert-red, #E63946)' }}
                icon={<Trash2 size={16} />}
                onClick={() => handleRevoke(share.token)}
              >
                Revoke
              </Button>
            </div>
          </div>
        </Card>
      ))}
    </div>
  );
};

export default ShareManager;
