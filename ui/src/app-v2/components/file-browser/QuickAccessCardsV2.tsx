import React from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { cardGrid, FileCardV2 } from './FileCardV2';

interface QuickAccessCardsV2Props {
  recentFiles: FileNode[];
  selectedIds: Set<string>;
  onToggleSelect: (id: string) => void;
  onOpenInspector: (file: FileNode) => void;
}

export const QuickAccessCardsV2: React.FC<QuickAccessCardsV2Props> = ({ recentFiles, selectedIds, onToggleSelect, onOpenInspector }) => {
  if (recentFiles.length === 0) return null;
  return (
    <section className="flex flex-col gap-3">
      <h2 className="text-xl font-semibold text-gs-text">Recent files</h2>
      <div className={cardGrid}>
        {recentFiles.slice(0, 4).map((file) => (
          <FileCardV2 key={file.id} file={file} selected={selectedIds.has(file.id)} onToggleSelect={onToggleSelect} onOpen={onOpenInspector} />
        ))}
      </div>
    </section>
  );
};
