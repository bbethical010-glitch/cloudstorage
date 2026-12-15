/**
 * Graphite Signal status and feedback components (G1): cards, status badges, progress bars, error cards
 * (P5 quiet / nudge / stop), toasts and empty states. Status always pairs an icon with a word.
 */
import React, { useId, useState } from 'react';
import { AppIcon, type IconName } from './AppIcon';
import { Button } from './controls';

export const Card: React.FC<React.HTMLAttributes<HTMLDivElement> & { selected?: boolean; padded?: boolean }> = ({
  selected = false, padded = true, className, children, ...rest
}) => (
  <div
    className={[
      'rounded-gs-card',
      selected ? 'bg-gs-primary-subtle border-2 border-gs-primary' : 'bg-gs-surface border border-gs-border',
      padded ? 'p-4' : '',
      className,
    ].filter(Boolean).join(' ')}
    {...rest}
  >
    {children}
  </div>
);

export type StatusKind =
  | 'uploading' | 'downloading' | 'completed' | 'failed' | 'paused' | 'pending'
  | 'shared' | 'syncing' | 'offline' | 'online' | 'warning' | 'neutral';

export const statusStyles: Record<StatusKind, { className: string; icon: IconName; label: string }> = {
  uploading: { className: 'bg-gs-primary-subtle text-gs-primary-text', icon: 'arrow-up', label: 'Uploading' },
  downloading: { className: 'bg-gs-info-bg text-gs-info', icon: 'download', label: 'Downloading' },
  completed: { className: 'bg-gs-success-bg text-gs-success', icon: 'check', label: 'Completed' },
  failed: { className: 'bg-gs-error-bg text-gs-error', icon: 'x', label: 'Failed' },
  paused: { className: 'bg-gs-surface-2 text-gs-neutral', icon: 'pause', label: 'Paused' },
  pending: { className: 'bg-gs-warning-bg text-gs-warning', icon: 'clock', label: 'Pending' },
  shared: { className: 'bg-gs-info-bg text-gs-info', icon: 'link', label: 'Shared' },
  syncing: { className: 'bg-gs-info-bg text-gs-info', icon: 'refresh-cw', label: 'Syncing' },
  offline: { className: 'bg-gs-surface-2 text-gs-neutral', icon: 'wifi-off', label: 'Offline' },
  online: { className: 'bg-gs-success-bg text-gs-success', icon: 'circle-check', label: 'Online' },
  warning: { className: 'bg-gs-warning-bg text-gs-warning', icon: 'triangle-alert', label: 'Needs review' },
  neutral: { className: 'bg-gs-surface-2 text-gs-neutral', icon: 'circle-x', label: 'Cancelled' },
};

export const StatusBadge: React.FC<{ kind: StatusKind; label?: string; className?: string }> = ({ kind, label, className }) => {
  const s = statusStyles[kind];
  return (
    <span className={['inline-flex items-center gap-1 rounded-gs-button pl-1.5 pr-2 py-0.5 text-xs font-medium whitespace-nowrap', s.className, className].filter(Boolean).join(' ')}>
      <AppIcon name={s.icon} size={14} strokeWidth={2} />
      {label ?? s.label}
    </span>
  );
};

export type ProgressTone = 'upload' | 'download' | 'success' | 'error' | 'paused' | 'pending';
const toneFill: Record<ProgressTone, string> = {
  upload: 'bg-gs-primary', download: 'bg-gs-info', success: 'bg-gs-success', error: 'bg-gs-error', paused: 'bg-gs-neutral', pending: 'bg-gs-warning',
};

/** 6 px progress bar with rounded ends; value 0–100, or undefined for indeterminate. */
export const ProgressBar: React.FC<{ value?: number; tone: ProgressTone; label: string; className?: string }> = ({ value, tone, label, className }) => {
  const clamped = value === undefined ? undefined : Math.max(0, Math.min(100, value));
  return (
    <div
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={clamped}
      className={['relative h-1.5 w-full overflow-hidden rounded-full bg-gs-surface-3', className].filter(Boolean).join(' ')}
    >
      {clamped === undefined ? (
        <span className={`absolute inset-y-0 w-1/3 rounded-full ${toneFill[tone]} motion-safe:animate-[gs-sweep_1.4s_linear_infinite]`} />
      ) : (
        <span className={`block h-full rounded-full transition-[width] duration-300 ${toneFill[tone]}`} style={{ width: `${clamped}%` }} />
      )}
    </div>
  );
};

export type ErrorLevel = 'quiet' | 'nudge' | 'stop';
const levelStyle: Record<ErrorLevel, { ring: string; icon: IconName; tint: string }> = {
  quiet: { ring: 'bg-gs-info-bg', icon: 'info', tint: 'text-gs-info' },
  nudge: { ring: 'bg-gs-warning-bg', icon: 'triangle-alert', tint: 'text-gs-warning' },
  stop: { ring: 'bg-gs-error-bg', icon: 'circle-alert', tint: 'text-gs-error' },
};

/**
 * P5 error card: what happened, why (one line), one fix the app can perform. While the app fixes it itself
 * (`selfFixing`) it shows progress instead of a button. Technical detail stays behind "Details for support".
 */
export const ErrorCard: React.FC<{
  level: ErrorLevel;
  title: string;
  why: string;
  fixLabel?: string;
  onFix?: () => void;
  selfFixing?: boolean;
  supportDetails?: string;
  className?: string;
}> = ({ level, title, why, fixLabel, onFix, selfFixing, supportDetails, className }) => {
  const [open, setOpen] = useState(false);
  const detailsId = useId();
  const s = levelStyle[level];
  return (
    <section
      role={level === 'stop' ? 'alert' : 'status'}
      aria-live={level === 'stop' ? 'assertive' : 'polite'}
      className={['flex flex-col gap-3 rounded-gs-card border border-gs-border bg-gs-surface p-4', className].filter(Boolean).join(' ')}
    >
      <div className="flex gap-3">
        <span className={`flex h-9 w-9 shrink-0 items-center justify-center rounded-full ${s.ring} ${s.tint}`}>
          <AppIcon name={s.icon} size={18} />
        </span>
        <div className="flex flex-col gap-1">
          <h3 className="text-base font-semibold text-gs-text">{title}</h3>
          <p className="text-sm text-gs-text-2">{why}</p>
        </div>
      </div>
      {selfFixing ? (
        <div className="flex flex-col gap-1.5">
          <ProgressBar tone="download" label="Fixing" />
          <p className="text-xs text-gs-text-2">Enablit is fixing this. No need to do anything.</p>
        </div>
      ) : fixLabel && onFix ? (
        <Button variant={level === 'stop' ? 'primary' : 'secondary'} onClick={onFix} className="self-start">{fixLabel}</Button>
      ) : null}
      {supportDetails && (
        <div>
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
            <pre id={detailsId} className="mt-1 whitespace-pre-wrap break-all rounded-gs-input bg-gs-surface-2 p-3 font-mono text-xs text-gs-text-2">
              {supportDetails}
            </pre>
          )}
        </div>
      )}
    </section>
  );
};

export type ToastKind = 'success' | 'error' | 'info';
const toastStyle: Record<ToastKind, { bar: string; icon: IconName; tint: string }> = {
  success: { bar: 'border-l-gs-success', icon: 'circle-check', tint: 'text-gs-success' },
  error: { bar: 'border-l-gs-error', icon: 'circle-x', tint: 'text-gs-error' },
  info: { bar: 'border-l-gs-info', icon: 'info', tint: 'text-gs-info' },
};

export const Toast: React.FC<{ kind: ToastKind; title: string; message?: string; actionLabel?: string; onAction?: () => void; onClose?: () => void }> = ({
  kind, title, message, actionLabel, onAction, onClose,
}) => {
  const s = toastStyle[kind];
  return (
    <div
      role={kind === 'error' ? 'alert' : 'status'}
      className={`flex items-start gap-3 rounded-gs-card border border-gs-border border-l-[3px] ${s.bar} bg-gs-surface-raised px-4 py-3 shadow-gs-float max-w-sm`}
    >
      <AppIcon name={s.icon} size={20} className={s.tint} />
      <div className="flex-1">
        <p className="text-sm font-semibold text-gs-text">{title}</p>
        {message && <p className="text-[13px] text-gs-text-2">{message}</p>}
      </div>
      {actionLabel && onAction && <Button size="sm" variant="tertiary" onClick={onAction}>{actionLabel}</Button>}
      {onClose && (
        <button type="button" aria-label="Dismiss" onClick={onClose} className="text-gs-text-2 hover:text-gs-text">
          <AppIcon name="x" size={16} />
        </button>
      )}
    </div>
  );
};

export const EmptyState: React.FC<{
  icon: IconName;
  title: string;
  message: string;
  action?: React.ReactNode;
  secondaryAction?: React.ReactNode;
}> = ({ icon, title, message, action, secondaryAction }) => (
  <div className="flex flex-col items-center gap-2 rounded-gs-card border border-dashed border-gs-border-strong bg-gs-surface px-6 py-10 text-center">
    <span className="mb-1 flex h-14 w-14 items-center justify-center rounded-gs-card bg-gs-surface-2 text-gs-text-2">
      <AppIcon name={icon} size={28} />
    </span>
    <h3 className="text-base font-semibold text-gs-text">{title}</h3>
    <p className="max-w-xs text-sm text-gs-text-2">{message}</p>
    {(action || secondaryAction) && <div className="mt-2 flex gap-2">{action}{secondaryAction}</div>}
  </div>
);
