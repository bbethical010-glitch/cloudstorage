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
              className={`relative flex-1 min-w-0 group
                        ${selectedIds.includes(file.id || file.path) ? 'border-2 border-primary/50 bg-primary/5' : ''}`}
              onClick={() => !selectedIds.includes(file.id || file.path) && onSelect(file)}
            >
              {/* Checkbox for selection */}
              <div className="absolute top-2 left-2 z-10">
                <Checkbox
                  checked={selectedIds.includes(file.id || file.path)}
                  onChange={(e) => {
                    e.stopPropagation(); // Prevent triggering file selection
                    onSelect(file);
                  }}
                  size="sm"
                  aria-label={`Select ${file.name}`}
                />
              </div>

              {/* File Container */}
              <div className="flex flex-col h-[120px] items-center justify-center p-4 rounded-lg bg-muted/50 group-hover:bg-muted/100 transition-colors cursor-pointer">
                {/* File Icon */}
                <div className="mb-3 flex h-9 w-9 items-center justify-center bg-muted rounded">
                  {file.isDirectory ? (
                    <svg className="h-4 w-4 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                            d="M3 7h10a2 2 0 002 2v10a2 2 0 01-2 2H3a2 2 0 01-2-2V9a2 2 0 002-2zm0 0v2a2 2 0 00-2 2H3a2 2 0 01-2-2V9a2 2 0 002 2zm10-1h3a2 2 0 012 2v6a2 2 0 01-2 2h-3a2 2 0 00-2-2V8a2 2 0 002-2z" />
                    </svg>
                  ) : (
                    <div className="h-4 w-4 flex items-center justify-center bg-primary/20 rounded">
                      <span className="text-xs font-medium text-primary">
                        {file.name.split('.').pop()?.toUpperCase() || 'FILE'}
                      </span>
                    </div>
                  )}

                  {/* File Name */}
                  <div className="mt-2 text-xs font-medium text-foreground text-center truncate max-w-[100px]">
                    {file.name}
                  </div>

                  {/* File Size (for files only) */}
                  {!file.isDirectory && (
                    <div className="mt-1 text-xs text-muted-foreground font-mono">
                      {(file.size / 1024 / 1024).toFixed(2)} MB
                    </div>
                  )}
                </div>
              </div>
            </div>
          ))}
        </div>
      )}
    </div>
  );
};