import React, { useState, useEffect } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { FileListView } from './FileListView';
import { FileGridView } from './FileGridView';

interface FileExplorerPanelProps {
  className?: string;
}

export const FileExplorerPanel = ({
  className = ''
}: FileExplorerPanelProps) => {
  const [viewMode, setViewMode] = useState<'list' | 'grid'>('list');
  const [searchTerm, setSearchTerm] = useState('');
  const [selectedFiles, setSelectedFiles] = useState<string[]>([]);

  // Mock data - would be replaced with actual API calls
  const mockFiles = [
    {
      id: '1',
      name: 'document.pdf',
      path: '/documents/document.pdf',
      isDirectory: false,
      size: 2457600, // 2.4 MB
      modifiedAt: Date.now() - 86400000, // 1 day ago
      mimeType: 'application/pdf'
    },
    {
      id: '2',
      name: 'photos',
      path: '/photos',
      isDirectory: true,
      modifiedAt: Date.now() - 172800000, // 2 days ago
    },
    {
      id: '3',
      name: 'vacation.jpg',
      path: '/photos/vacation.jpg',
      isDirectory: false,
      size: 5242880, // 5 MB
      modifiedAt: Date.now() - 86400000, // 1 day ago
      mimeType: 'image/jpeg'
    },
    {
      id: '4',
      name: 'project.zip',
      path: '/project.zip',
      isDirectory: false,
      size: 10485760, // 10 MB
      modifiedAt: Date.now() - 3600000, // 1 hour ago
      mimeType: 'application/zip'
    }
  ];

  // Filter and sort files based on search term
  const filteredFiles = mockFiles
    .filter(file =>
      file.name.toLowerCase().includes(searchTerm.toLowerCase())
    )
    .sort((a, b) =>
      a.name.localeCompare(b.name)
    );

  const handleToggleView = () => {
    setViewMode(viewMode === 'list' ? 'grid' : 'list');
  };

  const handleSelectFile = (fileId: string) => {
    setSelectedFiles(prev =>
      prev.includes(fileId)
        ? prev.filter(id => id !== fileId)
        : [...prev, fileId]
    );
  };

  const handleSelectAll = () => {
    if (selectedFiles.length === filteredFiles.length) {
      setSelectedFiles([]);
    } else {
      setSelectedFiles(filteredFiles.map(file => file.id));
    }
  };

  const handleDelete = () => {
    // Implement deletion logic
    console.log('Deleting files:', selectedFiles);
    setSelectedFiles([]);
  };

  return (
    <div className={`flex-1 flex flex-col overflow-hidden bg-background ${className}`}>
      {/* Header */}
      <div className="flex flex-col border-b border-divider bg-panel/50">
        {/* Breadcrumb */}
        <div className="flex items-center gap-2 px-4 py-2 text-xs text-muted-foreground overflow-hidden">
          <span>Home</span>
          <span>/</span>
          <span>Documents</span>
        </div>

        {/* Toolbar */}
        <div className="flex flex-wrap items-center gap-2 px-4 py-3">
          <div className="flex-1 min-w-0">
            <input
              type="text"
              placeholder="Search files..."
              value={searchTerm}
              onChange={(e) => setSearchTerm(e.target.value)}
              className="w-full pl-8 pr-4 py-2 rounded-lg bg-muted border border-divider
                       text-sm focus:outline-none focus:ring-2 focus:ring-primary focus:ring-offset-0
                       placeholder-text-muted-foreground"
            />
          </div>

          <div className="flex items-center gap-2">
            <Button
              variant="ghost"
              size="icon"
              onClick={() => {/* Handle upload */}}
              aria-label="Upload files"
            >
              <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                      d="M3 12h18M3 6h18M3 18h18" />
              </svg>
            </Button>

            <Button
              variant="ghost"
              size="icon"
              onClick={() => {/* Handle new folder */}}
              aria-label="New folder"
            >
              <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                      d="M12 8v4m0 4h.01M21 12a9 9 0 11-18 0 9 9 0 0118 0z" />
              </svg>
            </Button>

            <Button
              variant="ghost"
              size="icon"
              onClick={handleToggleView}
              aria-label={viewMode === 'list' ? 'Switch to grid view' : 'Switch to list view'}
            >
              {viewMode === 'list' ? (
                <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                        d="M4 6h16M4 10h16M4 14h16M4 18h16" />
                </svg>
              ) : (
                <svg className="h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                        d="M8 7V3m8 4V3m-9 8h10M5 21h14a2 2 0 002-2V9a2 2 0 00-2-2H5a2 2 0 00-2 2v10a2 2 0 002 2z" />
                </svg>
              )}
            </Button>

            {/* Selection Controls */}
            {selectedFiles.length > 0 && (
              <div className="flex items-center gap-2 ml-auto">
                <span className="text-xs text-muted-foreground">
                  {selectedFiles.length} selected
                </span>
                <Button
                  variant="destructive"
                  size="sm"
                  onClick={handleDelete}
                  className="px-3"
                >
                  Delete
                </Button>
              </div>
            )}
          </div>
        </div>
      </div>

      {/* Content Area */}
      <div className="flex-1 overflow-hidden">
        {/* File List / Grid View */}
        <div className="flex-1 overflow-auto p-4">
          {selectedFiles.length > 0 && (
            <div className="mb-4 flex items-center justify-between px-4">
              <span className="text-xs font-medium text-muted-foreground">
                {selectedFiles.length} selected
              </span>
              <div className="flex items-center gap-2">
                <button
                  onClick={handleSelectAll}
                  className="px-2 py-1 text-xs rounded hover:bg-muted/50 transition-colors"
                >
                  {selectedFiles.length === filteredFiles.length ? 'Deselect All' : 'Select All'}
                </button>
              </div>
            </div>
          )}

          {viewMode === 'list' ? (
            <FileListView
              files={filteredFiles}
              onSelect={handleSelectFile}
              selectedIds={selectedFiles}
            />
          ) : (
            <FileGridView
              files={filteredFiles}
              onSelect={handleSelectFile}
              selectedIds={selectedFiles}
            />
          )}
        </div>
      </div>

      {/* Footer - Upload Area */}
      <div className="border-t border-divider bg-panel/50">
        <div className="flex items-center gap-3 px-4 py-3">
          <div className="flex-1">
            <div className="relative">
              <input
                type="file"
                id="file-upload"
                className="absolute inset-0 w-full h-full opacity-0 cursor-pointer"
                onChange={(e) => {
                  // Handle file upload
                  console.log('Files selected:', e.target.files);
                }}
                multiple
              />
              <label
                htmlFor="file-upload"
                className="flex items-center justify-center w-full h-10 rounded-lg border border-dashed border-divider
                         text-sm text-muted-foreground hover:border-primary hover:text-primary
                         transition-colors"
              >
                <svg className="mr-2 h-4 w-4" fill="none" stroke="currentColor" viewBox="0 0 24 24">
                  <path strokeLinecap="round" strokeLinejoin="round" strokeWidth={2}
                        d="M7 16v4a2 2 0 002 2h6a2 2 0 002-2v-4m-8-4V4a2 2 0 012-2h4a2 2 0 012 2v6m-8 0L10 6 6 10" />
                </svg>
                <span>Drag & drop files here, or click to select</span>
              </label>
            </div>
          </div>

          <Button
            variant="primary"
            onClick={() => document.getElementById('file-upload')?.click()}
          >
            Upload Files
          </Button>
        </div>
      </div>
    </div>
  );
};