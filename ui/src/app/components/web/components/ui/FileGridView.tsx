import React from 'react';
import { Checkbox } from '@/components/ui/checkbox';

interface FileGridViewProps {
  files: Array<any>;
  onSelect: (file: any) => void;
  selectedIds: string[];
}

export const FileGridView = ({
  files,
  onSelect,
  selectedIds
}: FileGridViewProps) => {
  return (
    <div className="space-y-4">
      {files.length === 0 ? (
        <div className="text-center py-8 text-muted-foreground">
          <p className="mb-2">No files found</p>
          <p className="text-xs">
            Upload files to get started, or navigate to a different folder.
          </p>
        </div>
      ) : (
        <div className="grid grid-cols-1 sm:grid-cols-2 lg:grid-cols-3 gap-4">
          {files.map((file) => (
            <div
              key={file.id || file.path}
              className={`relative flex flex-col items-center justify-between
                        h-[120px] p-4 rounded-lg border border-divider
                        hover:bg-muted/50 hover:border-muted
                        transition-all duration-200
                        ${selectedIds.includes(file.id || file.path)
                          ? 'border-primary bg-primary/5'
                          : ''}`}
              onClick={() => !selectedIds.includes(file.id || file.path) && onSelect(file)}
            >
              {/* Selection checkbox (top-right) */}
              <div className="absolute top-2 right-2">
                <Checkbox
                  checked={selectedIds.includes(file.id || file.path)}
                  onChange={(e) => {
                    e.stopPropagation(); // Prevent selection toggle
                    onSelect(file);
                  }}
                  aria-label={`Select ${file.name}`}
                  className="h-4 w-4"
                />
              </div>

              {/* File Icon */}
              <div className="flex-shrink-0 h-10 w-10 flex items-center justify-center mb-3">
                {file.isDirectory ? (
                  <div className="h-8 w-8 bg-primary/20 rounded flex items-center justify-center">
                    <svg className="h-4 w-4 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                            d="M3 7h10a2 2 0 002 2v10a2 2 0 01-2 2H3a2 2 0 01-2-2V9a2 2 0 002-2zm0 0v2a2 2 0 00-2 2H3a2 2 0 01-2-2V9a2 2 0 002 2zm10-1h3a2 2 0 012 2v6a2 2 0 01-2 2h-3a2 2 0 00-2-2V8a2 2 0 002-2z" />
                    </svg>
                  </div>
                ) : (
                  <div className="h-8 w-8 bg-muted/50 rounded flex items-center justify-center">
                    <span className="text-xs font-medium text-muted-foreground">
                      {file.name.split('.').pop()?.toUpperCase() || 'FILE'}
                    </span>
                  </div>
                )}
              </div>

              {/* File Name */}
              <div className="text-xs font-medium text-foreground text-center truncate w-full max-w-[100px]">
                {file.name}
              </div>

              {/* File Info (bottom) */}
              <div className="mt-auto w-full text-xs text-muted-foreground text-center">
                {!file.isDirectory && (
                  <div className="flex items-center justify-center gap-1 mb-1">
                    <span className="font-mono">
                      {(file.size / 1024 / 1024).toFixed(1)}
                    </span>
                    <span>MB</span>
                  </div>
                )}
                <span className="font-mono">
                  {new Date(file.modifiedAt || 0).toLocaleDateString()}
                </span>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};