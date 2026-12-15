import React from 'react';
import { SquareLoaderV2 } from './SquareLoaderV2';

interface LoadingSkeletonV2Props {
  title?: string;
  description?: string;
  /** Kept for callers; no longer shown (it only said the phone's name wasn't known yet). */
  identityLabel?: string;
  ariaLabel?: string;
}

/** While the first folder listing loads: the square loader, then a calm line about what it is waiting for. */
export const LoadingSkeletonV2: React.FC<LoadingSkeletonV2Props> = ({
  title = 'Opening your files…',
  description = 'Waiting for your phone to send the list.',
  ariaLabel = 'Loading phone storage',
}) => (
  <div
    role="status"
    aria-label={ariaLabel}
    aria-busy="true"
    className="w-full min-h-[60vh] p-6 md:p-8 flex flex-col items-center justify-center gap-12 text-center"
  >
    <SquareLoaderV2 />
    <div className="flex flex-col gap-1">
      <h1 className="text-lg font-semibold text-gs-text">{title}</h1>
      <p className="text-sm text-gs-text-2">{description}</p>
    </div>
  </div>
);
