import React from 'react';
import { AppIcon, type IconName } from '../../components/ui/AppIcon';
import type { RequestErrorKind } from '../../lib/requestState';

interface ErrorStateV2Props {
  kind?: RequestErrorKind;
  title?: string;
  message?: string;
  onRetry?: () => void;
  /** Shown for errors the user can only acknowledge (for example a failed upload). */
  onDismiss?: () => void;
  compact?: boolean;
}

const errorCopy: Record<RequestErrorKind, { title: string; message: string; icon: IconName }> = {
  'authentication-expired': {
    title: 'Session expired',
    message: 'Your host session is no longer valid. Sign in again before retrying this request.',
    icon: 'clock-alert',
  },
  'phone-unavailable': {
    title: 'Phone unavailable',
    message: 'The Android host did not respond. Check the host connection, then try again.',
    icon: 'smartphone',
  },
  'storage-disconnected': {
    title: 'Storage unavailable',
    message: 'The host storage is disconnected or no longer accessible. Reconnect it, then try again.',
    icon: 'hard-drive',
  },
  'permission-denied': {
    title: 'Access denied',
    message: 'This session is not allowed to perform the request. Verify your role or sign in again.',
    icon: 'ban',
  },
  'timed-out': {
    title: 'Request timed out',
    message: 'The host took too long to respond. No successful result was recorded.',
    icon: 'timer-off',
  },
  'needs-review': {
    title: 'Operation needs review',
    message: 'The host did not confirm the final result. Inspect the destination before retrying.',
    icon: 'message-square-warning',
  },
  unsupported: {
    title: 'Operation unavailable',
    message: 'This operation is not supported by the current host contract.',
    icon: 'ban',
  },
  conflict: {
    title: 'Already on the phone',
    message: 'A file with this name already exists in that folder, or this exact upload already finished. Rename the file or check the folder before retrying.',
    icon: 'copy',
  },
  'too-large': {
    title: 'File too large',
    message: 'The phone or relay does not accept a request this large.',
    icon: 'file-warning',
  },
  busy: {
    title: 'Phone is busy',
    message: 'The phone or relay is handling other transfers. Wait a moment, then try again.',
    icon: 'hourglass',
  },
  generic: {
    title: 'Something went wrong',
    message: 'An unexpected error occurred while communicating with your phone.',
    icon: 'circle-alert',
  },
};

export const ErrorStateV2: React.FC<ErrorStateV2Props> = ({
  kind = 'generic',
  title,
  message,
  onRetry,
  onDismiss,
  compact = false,
}) => {
  const copy = errorCopy[kind];
  return (
    <div role="alert" aria-live="assertive" data-request-error-kind={kind} className={`w-full ${compact ? 'py-6 px-4': 'py-16 px-6'} flex flex-col items-center justify-center text-center`}>
      <div className={`${compact ? 'w-11 h-11 mb-3': 'w-16 h-16 mb-6'} bg-gs-error-bg border-2 border-gs-border flex items-center justify-center text-gs-error`}>
        <AppIcon name={copy.icon} size={30} />
      </div>
      <h3 className={`${compact ? 'text-lg': 'text-2xl'} font-headline font-extrabold uppercase tracking-tight text-gs-text mb-2`}>
        {title || copy.title}
      </h3>
      <p className="font-body text-sm text-gs-text-2 max-w-md mb-6 leading-relaxed">
        {message || copy.message}
      </p>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="flex items-center gap-2 px-5 py-2.5 bg-gs-text text-gs-bg border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
        >
          <AppIcon name="refresh-cw" size={18} />
          <span>Try again</span>
        </button>
      )}
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className="flex items-center gap-2 px-5 py-2.5 bg-gs-bg text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider transition-all"
        >
          <AppIcon name="x" size={18} />
          <span>Dismiss</span>
        </button>
      )}
    </div>
  );
};
