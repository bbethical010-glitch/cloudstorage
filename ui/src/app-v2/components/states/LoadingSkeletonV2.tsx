import React from 'react';
import { WeatherElement } from '../ui/Weather';

interface LoadingSkeletonV2Props {
  title?: string;
  description?: string;
  /** Kept for callers; no longer shown (it only said the phone's name wasn't known yet). */
  identityLabel?: string;
  ariaLabel?: string;
}

/** While the first folder listing loads: the weather "starting", a calm line and a still outline of the list. */
export const LoadingSkeletonV2: React.FC<LoadingSkeletonV2Props> = ({
  title = 'Opening your files…',
  description = 'Waiting for your phone to send the list.',
  ariaLabel = 'Loading phone storage',
}) => (
  <div role="status" aria-label={ariaLabel} aria-busy="true" className="w-full p-6 md:p-8 flex flex-col gap-6 max-w-7xl mx-auto">
    <div className="flex items-center gap-4 rounded-gs-card border border-gs-border bg-gs-surface p-5">
      <WeatherElement state="starting" size={56} decorative />
      <div className="flex flex-col">
        <h1 className="text-lg font-semibold text-gs-text">{title}</h1>
        <p className="text-sm text-gs-text-2">{description}</p>
      </div>
    </div>
    <div className="flex flex-col overflow-hidden rounded-gs-card border border-gs-border bg-gs-surface" aria-hidden="true">
      {[0, 1, 2, 3, 4, 5].map((i) => (
        <div key={i} className="flex items-center gap-3 border-b border-gs-border px-4 py-3 last:border-b-0">
          <div className="h-9 w-9 rounded-gs-button bg-gs-surface-2" />
          <div className="flex flex-1 flex-col gap-1.5">
            <div className="h-3 rounded-full bg-gs-surface-2" style={{ width: `${40 + ((i * 17) % 35)}%` }} />
            <div className="h-2.5 w-24 rounded-full bg-gs-surface-2" />
          </div>
        </div>
      ))}
    </div>
  </div>
);
