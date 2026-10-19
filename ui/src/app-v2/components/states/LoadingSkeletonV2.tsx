import React from 'react';

interface LoadingSkeletonV2Props {
  phoneName?: string;
  transferSpeed?: string;
}

export const LoadingSkeletonV2: React.FC<LoadingSkeletonV2Props> = ({
  phoneName,
  transferSpeed,
}) => {
  return (
    <div className="w-full p-6 md:p-8 flex flex-col gap-6 max-w-7xl mx-auto">
      {/* CONNECTION HERO BANNER */}
      <div className="w-full bg-primary-container border-2 border-primary shadow-[6px_6px_0px_#1a1a1a] p-5 md:p-6 flex flex-col md:flex-row md:items-center justify-between gap-5 relative overflow-hidden">
        {/* Decorative brutalist tag in top corner */}
        <div className="absolute -right-10 -top-8 rotate-12 bg-secondary text-surface font-headline font-black text-xs uppercase px-12 py-2 tracking-widest border border-primary pointer-events-none">
           LOADING HOST STATE
        </div>

        <div className="flex items-start md:items-center gap-4 z-10">
          {/* Animated Radar Disk */}
          <div className="w-14 h-14 bg-surface border-2 border-primary shadow-[3px_3px_0px_#1a1a1a] flex-shrink-0 flex items-center justify-center relative overflow-hidden">
            <svg className="w-full h-full p-1 radar-beam" viewBox="0 0 100 100">
              <circle cx="50" cy="50" fill="none" r="42" stroke="#1a1a1a" strokeDasharray="4 4" strokeWidth="3" />
              <circle cx="50" cy="50" fill="none" r="24" stroke="#1a1a1a" strokeWidth="2" />
              <line stroke="#e63b2e" strokeLinecap="round" strokeWidth="4" x1="50" x2="88" y1="50" y2="20" />
              <circle cx="50" cy="50" fill="#e63b2e" r="6" />
            </svg>
          </div>

          <div className="flex flex-col">
            <div className="flex items-center gap-2 mb-1 flex-wrap">
               <span className="inline-flex items-center gap-1.5 px-2 py-0.5 bg-surface text-on-surface border border-primary text-[10px] font-headline font-bold uppercase tracking-wider">
                 <span className="w-2 h-2 rounded-full bg-outline-variant" />
                 Connection pending
               </span>
               <span className="text-[10px] font-headline font-bold uppercase text-on-surface-variant">
                 {phoneName || 'Host name unavailable'}
              </span>
            </div>
            <h1 className="text-xl md:text-2xl lg:text-3xl font-headline font-extrabold uppercase tracking-tight text-on-primary-container leading-tight">
              Connecting to your phone storage...
            </h1>
            <p className="text-xs md:text-sm font-body text-on-primary-container/85 font-medium mt-0.5">
               Waiting for the host to report an authenticated file-list request.
            </p>
          </div>
        </div>

        {/* Quick Telemetry Counters */}
        <div className="flex items-center gap-3 z-10 flex-shrink-0 self-end md:self-center">
          <div className="bg-surface border-2 border-primary px-3 py-2 shadow-[2px_2px_0px_#1a1a1a] text-right">
            <div className="text-[9px] font-headline font-bold uppercase text-on-surface-variant">Discovered Files</div>
            <div className="text-lg font-headline font-black text-on-surface leading-tight">...</div>
          </div>
             <div className="bg-surface text-on-surface border-2 border-primary px-3 py-2 shadow-[2px_2px_0px_#1a1a1a] text-right">
               <div className="text-[9px] font-headline font-bold uppercase opacity-90">Transfer Speed</div>
               <div className="text-lg font-headline font-black leading-tight">{transferSpeed || 'Not measured'}</div>
          </div>
        </div>
      </div>

      {/* SKELETON TOOLBAR & PATHWAY */}
      <div className="w-full bg-surface-container-low border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] p-3 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <div className="w-8 h-8 skeleton-box border border-primary flex items-center justify-center">
            <span className="material-symbols-outlined text-[16px] text-on-surface-variant">home</span>
          </div>
          <span className="font-headline font-black text-sm text-on-surface-variant">/</span>
          <div className="h-8 w-28 skeleton-box border border-primary" />
          <span className="font-headline font-black text-sm text-on-surface-variant">/</span>
          <div className="h-8 w-36 skeleton-box border border-primary hidden sm:block" />
        </div>
        <div className="flex items-center gap-2 flex-wrap">
          <div className="h-8 w-44 skeleton-box border border-primary hidden md:block" />
          <div className="h-8 w-24 skeleton-box border border-primary" />
          <div className="h-8 w-24 skeleton-box border border-primary" />
          <div className="h-8 w-8 skeleton-box border border-primary" />
        </div>
      </div>

      {/* SKELETON CARDS */}
      <div className="flex flex-col gap-3">
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2">
            <span className="w-3 h-3 bg-secondary border border-primary" />
            <span className="text-xs font-headline font-extrabold uppercase tracking-widest text-on-surface">
              Scanning Storage...
            </span>
          </div>
          <div className="h-4 w-24 skeleton-box border border-outline-variant" />
        </div>
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-4 gap-4">
          {[1, 2, 3, 4].map((i) => (
            <div key={i} className="bg-surface-bright border-2 border-primary shadow-[3px_3px_0px_#1a1a1a] p-3 flex flex-col gap-3">
              <div className="flex items-center justify-between">
                <div className="flex items-center gap-2">
                  <div className="w-6 h-6 bg-primary-container border border-primary flex items-center justify-center">
                    <span className="material-symbols-outlined text-[14px]">description</span>
                  </div>
                  <div className="h-4 w-28 skeleton-box border border-outline-variant" />
                </div>
                <div className="w-4 h-4 skeleton-box rounded-full" />
              </div>
              <div className="w-full h-32 skeleton-box border border-primary relative flex items-center justify-center">
                <span className="material-symbols-outlined text-4xl text-on-surface-variant/30">photo_library</span>
              </div>
              <div className="flex items-center justify-between pt-1 border-t border-outline-variant/60">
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
