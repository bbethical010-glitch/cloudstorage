import React, { useId, useState } from 'react';
import { AppIcon, type IconName } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { WEB_FIX_LABELS, WEB_PROBLEMS } from '../../lib/copy.generated';
import type { RequestErrorKind } from '../../lib/requestState';

interface ErrorStateV2Props {
  kind?: RequestErrorKind;
  /** Overrides the approved title (rarely needed). */
  title?: string;
  /** A plain sentence from the caller that replaces the approved "why" line. */
  message?: string;
  /** Raw technical text (server codes, HTTP status). Folded under "Details for support". */
  details?: string;
  onRetry?: () => void;
  /** Shown for errors the user can only acknowledge (for example a failed upload). */
  onDismiss?: () => void;
  compact?: boolean;
}

const icons: Record<RequestErrorKind, IconName> = {
  'authentication-expired': 'clock-alert',
  'phone-unavailable': 'smartphone',
  'storage-disconnected': 'hard-drive',
  'permission-denied': 'ban',
  'timed-out': 'timer-off',
  'needs-review': 'message-square-warning',
  unsupported: 'ban',
  conflict: 'copy',
  'too-large': 'file-warning',
  busy: 'hourglass',
  generic: 'circle-alert',
};

/**
 * A request that did not work, in the P5 shape (G4): approved title, one plain line of why, one real fix.
 * The words come from design/copy/errors.json (copy.generated.ts), the same source as the Android app.
 */
export const ErrorStateV2: React.FC<ErrorStateV2Props> = ({
  kind = 'generic',
  title,
  message,
  details,
  onRetry,
  onDismiss,
  compact = false,
}) => {
  const copy = WEB_PROBLEMS[kind];
  const [open, setOpen] = useState(false);
  const detailsId = useId();
  const stop = copy.level === 'stop';
  // The retry button only ever retries, so it always says so (a sign-in lives on the sign-in screen).
  const retryLabel = WEB_FIX_LABELS.TRY_AGAIN;
  return (
    <div
      role="alert"
      aria-live="assertive"
      data-request-error-kind={kind}
      className={`w-full ${compact ? 'py-6 px-4' : 'py-14 px-6'} flex flex-col items-center justify-center text-center`}
    >
      <span
        className={`${compact ? 'h-10 w-10 mb-3' : 'h-14 w-14 mb-5'} flex items-center justify-center rounded-gs-card border-2 border-gs-outline text-gs-text ${stop ? 'bg-gs-tint-red' : 'bg-gs-tint-mustard'}`}
      >
        <AppIcon name={icons[kind]} size={compact ? 20 : 26} />
      </span>
      <h3 className={`${compact ? 'text-lg' : 'text-2xl'} font-bold text-gs-text mb-1.5`}>{title || copy.title}</h3>
      <p className="text-sm text-gs-text-2 max-w-md mb-5 leading-relaxed">{message || copy.why}</p>
      <div className="flex flex-wrap items-center justify-center gap-2">
        {onRetry && (
          <Button variant={stop ? 'primary' : 'secondary'} onClick={onRetry} icon="refresh-cw">{retryLabel}</Button>
        )}
        {onDismiss && (
          <Button variant="tertiary" onClick={onDismiss} icon="x">Dismiss</Button>
        )}
      </div>
      {details && details !== message && (
        <div className="mt-4">
          <button
            type="button"
            aria-expanded={open}
            aria-controls={detailsId}
            onClick={() => setOpen((v) => !v)}
            className="inline-flex min-h-9 items-center gap-1 text-[13px] font-medium text-gs-text-2 hover:text-gs-text"
          >
            <AppIcon name={open ? 'chevron-up' : 'chevron-down'} size={16} />
            Details for support
          </button>
          {open && (
            <pre id={detailsId} className="mt-1 max-w-md whitespace-pre-wrap break-all rounded-gs-input bg-gs-surface-2 p-3 text-left font-mono text-xs text-gs-text-2">
              {details}
            </pre>
          )}
        </div>
      )}
    </div>
  );
};
