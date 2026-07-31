import React from 'react';
import { Checkbox } from '@/components/ui/checkbox';

interface FileListViewProps {
  files: Array<any>;
  onSelect: (file: any) => void;
  selectedIds: string[];
}

export const FileListView = ({
  files,
  onSelect,
  selectedIds
}: FileListViewProps) => {
  const handleRowClick = (file: any) => {
    // Don't trigger selection if click was on checkbox
    // This would be handled differently in a real implementation
  };

  const handleCheckboxChange = (file: any, e: React.ChangeEvent<HTMLInputElement>) => {
    e.stopPropagation(); // Prevent row selection when checkbox changes
    onSelect(file);
  };

  return (
    <div className="divide-y divide-divider">
      {files.length === 0 ? (
        <div className="py-8 text-center text-muted-foreground">
          <p className="mb-2">No files found</p>
          <p className="text-xs">
            Upload files to get started, or navigate to a different folder.
          </p>
        </div>
      ) : (
        <>
          {files.map((file) => (
            <div
              key={file.id || file.path}
              className={`flex items-center px-4 py-3 cursor-pointer select-none hover:bg-muted/50
                        ${selectedIds.includes(file.id || file.path) ? 'bg-primary/10 border-l-2 border-primary' : ''}`}
              onClick={() => !selectedIds.includes(file.id || file.path) && onSelect(file)}
            >
              {/* Checkbox */}
              <div className="shrink-0">
                <Checkbox
                  checked={selectedIds.includes(file.id || file.path)}
                  onChange={(e) => handleCheckboxChange(file, e)}
                  aria-label={`Select ${file.name}`}
                />
              </div>

              {/* File Icon & Name */}
              <div className="flex-1 min-w-0 flex items-center gap-3">
                <div className="flex-shrink-0 h-9 w-9 flex items-center justify-center bg-muted/50 rounded">
                  {file.isDirectory ? (
                    <svg className="h-4 w-4 text-primary" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                      <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                            d="M3 7h10a2 2 0 002 2v10a2 2 0 01-2 2H3a2 2 0 01-2-2V9a2 2 0 002-2zm0 0v2a2 2 0 00-2 2H3a2 2 0 01-2-2V9a2 2 0 002 2zm10-1h3a2 2 0 012 2v6a2 2 0 01-2 2h-3a2 2 0 00-2-2V8a2 2 0 002-2z" />
                    </svg>
                  ) : (
                    <div className="h-4 w-4 bg-primary/20 rounded flex items-center justify-center">
                      <span className="text-xs font-medium text-primary">
                        {file.name.split('.').pop()?.toUpperCase() || 'FILE'}
                      </span>
                    </div>
                  )}
                </div>

                <div className="min-w-0">
                  <div className="flex items-center">
                    <span className="font-medium text-foreground truncate max-w-xs">
                      {file.name}
                    </span>
                    {!file.isDirectory && (
                      <span className="ml-2 inline-flex items-center px-2 py-0.5 rounded text-xs font-medium">
                        {file.mimeType?.split('/')[0] || 'file'}
                      </span>
                    )}
                  </div>
                  <p className="text-xs text-muted-foreground truncate">
                    {file.path}
                  </p>
                </div>
              </div>

              {/* File Size */}
              <div className="flex-shrink-0 text-right pr-4">
                <p className="text-xs font-mono text-muted-foreground whitespace-nowrap">
                  {file.isDirectory ? '--' : (file.size / 1024 / 1024).toFixed(2) + ' MB'}
                </p>
              </div>

              {/* Modified Date */}
              <div className="hidden md:table-cell text-right pr-4">
                <p className="text-xs text-muted-foreground whitespace-nowrap">
                  {new Date(file.modifiedAt || 0).toLocaleDateString()}
                </p>
              </div>
            </div>
          ))}
        </>
      )}
    </div>
  );
};