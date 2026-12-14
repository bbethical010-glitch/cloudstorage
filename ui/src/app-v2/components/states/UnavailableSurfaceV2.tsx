import React from 'react';

interface UnavailableSurfaceV2Props {
  surface: string;
  onBackToFiles: () => void;
}

/** Honest destination for a visible navigation item without a shipped data contract. */
export const UnavailableSurfaceV2: React.FC<UnavailableSurfaceV2Props> = ({ surface, onBackToFiles }) => (
  <section
    data-surface="unavailable"
    aria-labelledby="unavailable-surface-title"
    className="w-full min-h-[420px] flex flex-col items-center justify-center text-center px-6 py-16"
  >
    <div className="w-16 h-16 mb-6 bg-gs-surface-2 border-2 border-gs-border flex items-center justify-center text-gs-text">
      <span aria-hidden="true" className="material-symbols-outlined text-3xl">block</span>
    </div>
    <h1 id="unavailable-surface-title" className="text-2xl font-headline font-extrabold uppercase tracking-tight text-gs-text mb-2">
      {surface} unavailable
    </h1>
    <p className="font-body text-sm text-gs-text-2 max-w-md mb-6 leading-relaxed">
      This surface is visible for navigation compatibility, but its data contract is not shipped in this release. No other file view was opened.
    </p>
    <button
      type="button"
      onClick={onBackToFiles}
      className="flex items-center gap-2 px-5 py-2.5 bg-gs-text text-gs-bg border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
    >
      <span aria-hidden="true" className="material-symbols-outlined text-[18px]">folder</span>
      <span>Back to My Files</span>
    </button>
  </section>
);
