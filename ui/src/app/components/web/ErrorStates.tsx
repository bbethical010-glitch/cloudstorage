import React, { useState } from 'react';

interface ErrorStateProps {
  icon: string;
  title: string;
  description: string;
  primaryAction?: { label: string; onClick: () => void };
  secondaryAction?: { label: string; onClick: () => void };
  roleBadge?: string;
  details?: string;
}

function ErrorStateBase({ icon, title, description, primaryAction, secondaryAction, roleBadge, details }: ErrorStateProps) {
  const [showDetails, setShowDetails] = useState(false);
  return (
    <div className="esc-card min-h-[500px] grid place-items-center text-center">
      <div className="max-w-lg">
        <div className="mx-auto mb-8 text-[80px] leading-none opacity-60">{icon}</div>
        <h2 style={{ fontFamily: 'var(--font-display)', fontSize: '48px', lineHeight: 1.05, marginBottom: '16px' }}>{title}</h2>
        <p className="mb-6 text-xl text-[var(--esc-muted)]">{description}</p>
        {roleBadge && <span className="esc-badge warning mb-6 inline-block">{roleBadge}</span>}
        <div className="flex items-center justify-center gap-4 mt-4">
          {primaryAction && <button className="esc-btn-primary" onClick={primaryAction.onClick}>{primaryAction.label}</button>}
          {secondaryAction && <button className="esc-btn-secondary" onClick={secondaryAction.onClick}>{secondaryAction.label}</button>}
        </div>
        {details && (
          <div className="mt-8">
            <button className="esc-btn-ghost text-sm" onClick={() => setShowDetails(v => !v)}>{showDetails ? 'Hide details' : 'Show details'}</button>
            {showDetails && (
              <div className="mt-3 rounded-xl border-2 border-[var(--esc-border)] bg-[var(--esc-canvas)] p-4 text-left">
                <pre className="text-xs overflow-auto whitespace-pre-wrap" style={{ fontFamily: 'var(--font-mono)' }}>{details}</pre>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  );
}

export function NoInternetState({ onRetry, details }: { onRetry: () => void; details?: string }) {
  return <ErrorStateBase icon="📡" title="No internet connection." description="Check your network connection and try again." primaryAction={{ label: 'Retry Connection', onClick: onRetry }} details={details} />;
}

export function NodeOfflineState({ onWake, onCheck, details }: { onWake: () => void; onCheck: () => void; details?: string }) {
  return <ErrorStateBase icon="🖥️" title="Your node is offline." description="The Android device running your storage node is not reachable. Try waking it or check the device." primaryAction={{ label: 'Try Wake', onClick: onWake }} secondaryAction={{ label: 'Check Again', onClick: onCheck }} details={details} />;
}

export function SlowNetworkState({ onContinue, onCancel, details }: { onContinue: () => void; onCancel: () => void; details?: string }) {
  return <ErrorStateBase icon="🐢" title="Slow connection detected." description="Transfers may be slower than usual. You can continue or wait for a better connection." primaryAction={{ label: 'Continue Anyway', onClick: onContinue }} secondaryAction={{ label: 'Cancel', onClick: onCancel }} details={details} />;
}

export function SessionExpiredState({ onLogin, details }: { onLogin: () => void; details?: string }) {
  return <ErrorStateBase icon="🔒" title="Your session has expired." description="Please log in again to continue accessing your files." primaryAction={{ label: 'Log In', onClick: onLogin }} details={details} />;
}

export function PermissionDeniedState({ role, onBack, details }: { role: string; onBack: () => void; details?: string }) {
  return <ErrorStateBase icon="🛡️" title="Access not permitted." description="Your current role does not have permission for this action. Contact the node owner to request access." primaryAction={{ label: 'Go Back', onClick: onBack }} roleBadge={role} details={details} />;
}

export function StorageFullState({ onDismiss, details }: { onDismiss: () => void; details?: string }) {
  return <ErrorStateBase icon="⚠️" title="Storage is full." description="Free up space on your device before uploading more files. Delete unused files or expand your storage." primaryAction={{ label: 'Dismiss', onClick: onDismiss }} details={details} />;
}

export function ShareLinkInvalidState({ reason, onHome, details }: { reason: 'expired' | 'revoked' | 'not_found'; onHome: () => void; details?: string }) {
  const reasons = { expired: 'This share link has expired.', revoked: 'This share link has been revoked by the owner.', not_found: 'This share link could not be found.' };
  return <ErrorStateBase icon="🔗" title="This link is unavailable." description={reasons[reason] || 'The share link is no longer valid.'} primaryAction={{ label: 'Return Home', onClick: onHome }} details={details} />;
}
