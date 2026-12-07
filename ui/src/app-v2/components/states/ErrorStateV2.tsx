import React from 'react';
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

const errorCopy: Record<RequestErrorKind, { title: string; message: string; icon: string }> = {
  'authentication-expired': {
    title: 'Session expired',
    message: 'Your host session is no longer valid. Sign in again before retrying this request.',
    icon: 'lock_clock',
  },
  'phone-unavailable': {
    title: 'Phone unavailable',
    message: 'The Android host did not respond. Check the host connection, then try again.',
    icon: 'phonelink_erase',
  },
  'storage-disconnected': {
    title: 'Storage unavailable',
    message: 'The host storage is disconnected or no longer accessible. Reconnect it, then try again.',
    icon: 'storage',
  },
  'permission-denied': {
    title: 'Access denied',
    message: 'This session is not allowed to perform the request. Verify your role or sign in again.',
    icon: 'block',
  },
  'timed-out': {
    title: 'Request timed out',
    message: 'The host took too long to respond. No successful result was recorded.',
    icon: 'hourglass_disabled',
  },
  'needs-review': {
    title: 'Operation needs review',
    message: 'The host did not confirm the final result. Inspect the destination before retrying.',
    icon: 'rate_review',
  },
  unsupported: {
    title: 'Operation unavailable',
    message: 'This operation is not supported by the current host contract.',
    icon: 'block',
  },
  conflict: {
    title: 'Already on the phone',
    message: 'A file with this name already exists in that folder, or this exact upload already finished. Rename the file or check the folder before retrying.',
    icon: 'file_copy',
  },
  'too-large': {
    title: 'File too large',
    message: 'The phone or relay does not accept a request this large.',
    icon: 'data_alert',
  },
  busy: {
    title: 'Phone is busy',
    message: 'The phone or relay is handling other transfers. Wait a moment, then try again.',
    icon: 'hourglass_top',
  },
  generic: {
    title: 'Something went wrong',
    message: 'An unexpected error occurred while communicating with your phone.',
    icon: 'error',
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
    <div role="alert" aria-live="assertive" data-request-error-kind={kind} className={`w-full ${compact ? 'py-6 px-4' : 'py-16 px-6'} flex flex-col items-center justify-center text-center`}>
      <div className={`${compact ? 'w-11 h-11 mb-3' : 'w-16 h-16 mb-6'} bg-error-container border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] flex items-center justify-center text-error`}>
        <span aria-hidden="true" className="material-symbols-outlined text-3xl">{copy.icon}</span>
      </div>
      <h3 className={`${compact ? 'text-lg' : 'text-2xl'} font-headline font-extrabold uppercase tracking-tight text-on-surface mb-2`}>
        {title || copy.title}
      </h3>
      <p className="font-body text-sm text-on-surface-variant max-w-md mb-6 leading-relaxed">
        {message || copy.message}
      </p>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="flex items-center gap-2 px-5 py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[4px_4px_0px_#1a1a1a] hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5"
        >
          <span aria-hidden="true" className="material-symbols-outlined text-[18px]">refresh</span>
          <span>Try again</span>
        </button>
      )}
      {onDismiss && (
        <button
          type="button"
          onClick={onDismiss}
          className="flex items-center gap-2 px-5 py-2.5 bg-surface text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[4px_4px_0px_#1a1a1a] transition-all active:translate-x-0.5 active:translate-y-0.5"
        >
          <span aria-hidden="true" className="material-symbols-outlined text-[18px]">close</span>
          <span>Dismiss</span>
        </button>
      )}
    </div>
  );
};
