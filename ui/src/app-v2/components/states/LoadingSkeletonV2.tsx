import React from 'react';

interface LoadingSkeletonV2Props {
  title?: string;
  description?: string;
  identityLabel?: string;
  ariaLabel?: string;
}

export const LoadingSkeletonV2: React.FC<LoadingSkeletonV2Props> = ({
  title = 'Connecting to your phone storage...',
  description = 'Waiting for the host to report an authenticated file-list request.',
  identityLabel = 'Host identity pending',
  ariaLabel = 'Loading phone storage',
}) => {
  return (
    <div role="status" aria-label={ariaLabel} aria-busy="true" className="w-full p-6 md:p-8 flex flex-col gap-6 max-w-7xl mx-auto">
      {/* CONNECTION HERO BANNER */}
      <div className="w-full bg-gs-primary-subtle border-2 border-gs-border p-5 md:p-6 flex flex-col md:flex-row md:items-center justify-between gap-5 relative overflow-hidden">
        {/* Decorative brutalist tag in top corner */}
        <div className="absolute -right-10 -top-8 rotate-12 bg-gs-error-bg text-gs-error font-headline font-black text-xs uppercase px-12 py-2 tracking-widest border border-gs-border pointer-events-none">
           LOADING HOST STATE
        </div>

        <div className="flex items-start md:items-center gap-4 z-10">
          {/* Animated Radar Disk */}
          <div className="w-14 h-14 bg-gs-bg border-2 border-gs-border flex-shrink-0 flex items-center justify-center relative overflow-hidden">
            <svg className="w-full h-full p-1 radar-beam" viewBox="0 0 100 100">
              <circle className="stroke-gs-text" cx="50" cy="50" fill="none" r="42" strokeDasharray="4 4" strokeWidth="3" />
              <circle className="stroke-gs-text" cx="50" cy="50" fill="none" r="24" strokeWidth="2" />
              <line className="stroke-gs-primary" strokeLinecap="round" strokeWidth="4" x1="50" x2="88" y1="50" y2="20" />
              <circle className="fill-gs-primary" cx="50" cy="50" r="6" />
            </svg>
          </div>

          <div className="flex flex-col">
            <div className="flex items-center gap-2 mb-1 flex-wrap">
               <span className="inline-flex items-center gap-1.5 px-2 py-0.5 bg-gs-bg text-gs-text border border-gs-border text-[10px] font-headline font-bold uppercase tracking-wider">
                 <span className="w-2 h-2 rounded-full bg-gs-border" />
                 Connection pending
               </span>
                <span className="text-[10px] font-headline font-bold uppercase text-gs-text-2">
                  {identityLabel}
                </span>
            </div>
            <h1 className="text-xl md:text-2xl lg:text-3xl font-headline font-extrabold uppercase tracking-tight text-gs-text leading-tight">
               {title}
            </h1>
            <p className="text-xs md:text-sm font-body text-gs-text/85 font-medium mt-0.5">
                {description}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-3 z-10 flex-shrink-0 self-end md:self-center" aria-hidden="true">
          <div className="h-12 w-28 skeleton-box border-2 border-gs-border" />
          <div className="h-12 w-28 skeleton-box border-2 border-gs-border" />
        </div>
      </div>

      {/* SKELETON TOOLBAR & PATHWAY */}
      <div className="w-full bg-gs-surface-2 border-2 border-gs-border p-3 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <div className="w-8 h-8 skeleton-box border border-gs-border flex items-center justify-center">
            <span className="material-symbols-outlined text-[16px] text-gs-text-2">home</span>
          </div>
          <span className="font-headline font-black text-sm text-gs-text-2">/</span>
          <div className="h-8 w-28 skeleton-box border border-gs-border" />
          <span className="font-headline font-black text-sm text-gs-text-2">/</span>
          <div className="h-8 w-36 skeleton-box border border-gs-border hidden sm:block" />
        </div>
        <div className="flex items-center gap-2 flex-wrap">
          <div className="h-8 w-44 skeleton-box border border-gs-border hidden md:block" />
          <div className="h-8 w-24 skeleton-box border border-gs-border" />
          <div className="h-8 w-24 skeleton-box border border-gs-border" />
          <div className="h-8 w-8 skeleton-box border border-gs-border" />
        </div>
      </div>

      {/* SKELETON CARDS */}
      <div className="flex flex-col gap-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <span className="w-3 h-3 bg-gs-error-bg border border-gs-border" />
            <span className="text-xs font-headline font-extrabold uppercase tracking-widest text-gs-text">
              Loading phone storage…
            </span>
          </div>
          <div className="h-4 w-24 skeleton-box border border-gs-border" />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="bg-gs-surface border-2 border-gs-border p-3 flex flex-col gap-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <div className="w-6 h-6 bg-gs-primary-subtle border border-gs-border flex items-center justify-center">
                    <span className="material-symbols-outlined text-[14px]">description</span>
                  </div>
                  <div className="h-4 w-28 skeleton-box border border-gs-border" />
                </div>
                <div className="w-4 h-4 skeleton-box rounded-full" />
              </div>
              <div className="w-full h-32 skeleton-box border border-gs-border relative flex items-center justify-center">
                <span className="material-symbols-outlined text-4xl text-gs-text-2/30">photo_library</span>
              </div>
              <div className="flex items-center justify-between pt-1 border-t border-gs-border/60">
                <div className="h-3 w-16 skeleton-box" />
                <div className="h-3 w-12 skeleton-box" />
              </div>
            </div>
          ))}
        </div>
      </div>
    </div>
  );
};
