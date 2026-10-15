import React from 'react';
import { Folder, FileText, Check } from 'lucide-react';
import type { FileNode } from '../../console/types';

interface FileListViewProps {
  files: any[];
  selectedIds?: string[];
  onSelect?: (file: any) => void;
  onNavigate?: (path: string) => void;
}

export const FileListView: React.FC<FileListViewProps> = ({
  files = [],
  selectedIds = [],
  onSelect,
  onNavigate,
}) => {
  return (
    <div
      style={{
        display: 'flex',
        flexDirection: 'column',
        backgroundColor: 'var(--esc-surface, #FFFFFF)',
        border: '1.5px solid var(--esc-border, #E5E1D8)',
        borderRadius: 'var(--radius-md, 16px)',
        overflow: 'hidden',
      }}
    >
      {files.map((file) => {
        const id = file.id || file.path;
        const isSelected = selectedIds.includes(id);

        return (
          <div
            key={id}
            onClick={() => onSelect?.(file)}
            className="pressable"
            style={{
              display: 'flex',
              alignItems: 'center',
              gap: '12px',
              padding: '12px 16px',
              borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
              backgroundColor: isSelected ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
              cursor: 'pointer',
              userSelect: 'none',
            }}
          >
            {/* Custom accessible checkbox */}
            <button
              type="button"
              role="checkbox"
              aria-checked={isSelected}
              aria-label={`Select ${file.name}`}
              data-state={isSelected ? 'checked' : 'unchecked'}
              onClick={(e) => {
                e.stopPropagation();
                onSelect?.(file);
              }}
              style={{
                width: '20px',
                height: '20px',
                borderRadius: '4px',
                border: isSelected ? '2px solid var(--esc-midnight, #254B73)' : '1.5px solid var(--esc-border, #E5E1D8)',
                backgroundColor: isSelected ? 'var(--esc-midnight, #254B73)' : '#FFFFFF',
                color: '#FFFFFF',
                display: 'flex',
                alignItems: 'center',
                justifyContent: 'center',
                cursor: 'pointer',
                padding: 0,
                flexShrink: 0,
              }}
            >
              {isSelected && <Check size={14} />}
            </button>

            <div style={{ color: 'var(--esc-midnight, #254B73)', display: 'flex' }}>
              {file.isDirectory ? <Folder size={20} /> : <FileText size={20} />}
            </div>

            <span style={{ fontSize: '15px', fontWeight: 600, color: 'var(--esc-ink, #202A35)' }}>
              {file.name}
            </span>
          </div>
        );
      })}
    </div>
  );
};
