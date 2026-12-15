import React from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';

interface UnavailableSurfaceV2Props {
  surface: string;
  onBackToFiles: () => void;
}

/** An honest page for a section that isn't ready yet: no other view is opened in its place. */
export const UnavailableSurfaceV2: React.FC<UnavailableSurfaceV2Props> = ({ surface, onBackToFiles }) => (
  <section
    data-surface="unavailable"
    aria-labelledby="unavailable-surface-title"
    className="w-full min-h-[420px] flex flex-col items-center justify-center text-center px-6 py-16"
  >
    <span className="mb-5 flex h-14 w-14 items-center justify-center rounded-full bg-gs-surface-2 text-gs-text-2">
      <AppIcon name="hourglass" size={26} />
    </span>
    <h1 id="unavailable-surface-title" className="mb-1.5 text-xl font-semibold text-gs-text">
      {surface} isn’t here yet
    </h1>
    <p className="mb-6 max-w-md text-sm leading-relaxed text-gs-text-2">
      This part of Enablit is coming in a later update. Everything else works as usual.
    </p>
    <Button variant="secondary" icon="folder" onClick={onBackToFiles}>Back to all files</Button>
  </section>
);
