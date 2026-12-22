import React, { useMemo } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import type { PickKeys } from '../../lib/pick';
import { cardGrid, FileCardV2, type PickProps } from './FileCardV2';

interface QuickAccessCardsV2Props extends PickProps {
  recentFiles: FileNode[];
  selectedIds: Set<string>;
  selecting?: boolean;
  onActivate: (file: FileNode, keys: PickKeys) => void;
  onOpenInspector: (file: FileNode) => void;
}

export const QuickAccessCardsV2: React.FC<QuickAccessCardsV2Props> = ({ recentFiles, selectedIds, selecting, onToggleSelect, onHold, onActivate, onOpenInspector }) => {
  const newest = useMemo(() => [...recentFiles].sort((a, b) => (b.lastModified ?? 0) - (a.lastModified ?? 0)).slice(0, 4), [recentFiles]);
  if (newest.length === 0) return null;
  return (
    <section className="flex flex-col gap-3">
      <h2 className="text-xl font-semibold text-gs-text">Recent files</h2>
      <div className={cardGrid}>
        {newest.map((file) => (
          <FileCardV2 key={file.id} file={file} selected={selectedIds.has(file.id)} selecting={selecting}
            onToggleSelect={onToggleSelect} onHold={onHold} onActivate={onActivate} onDetails={onOpenInspector} />
        ))}
      </div>
    </section>
  );
};
