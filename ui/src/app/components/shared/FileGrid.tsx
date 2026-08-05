import React from "react";
import { useSyncStatus } from "../../hooks/useSyncStatus";
import { FileNode } from "../web/console/types";
import { AnimatedFolder } from "./UIUtils";

export interface FileGridProps {
  files: FileNode[];
  selectedFile: FileNode | null;
  selectedFiles: Set<string>;
  toggleSelection: (e: any, id: string, index: number) => void;
  navigateTo: (path: string) => void;
  setSelectedFile: (file: FileNode) => void;
  getFileIcon: (name: string, isDirectory: boolean, className: string) => React.ReactNode;
  formatSize: (size: number) => string;
}

export function FileGrid({
  files,
  selectedFile,
  selectedFiles,
  toggleSelection,
  navigateTo,
  setSelectedFile,
  getFileIcon,
  formatSize,
}: FileGridProps) {
  const { entriesMap } = useSyncStatus('');

  return (
    <div className="file-grid">
      {files.map((file, index) => (
        <div
          key={file.id}
          className={`file-grid-item ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""}`}
          onClick={(e) => {
            toggleSelection(e, file.id, index);
          }}
          onDoubleClick={() => {
            if (file.isDirectory) navigateTo(file.path);
            else setSelectedFile(file);
          }}
        >
          <div style={{ position: "absolute", top: 8, right: 8, zIndex: 10 }}>
            <input
              type="checkbox"
              className="h-3 w-3 rounded border-[#374151] bg-[var(--surface-frost-white)]"
              checked={selectedFiles.has(file.id)}
              onChange={(e) => {
                const fakeEvent = {
                  stopPropagation: () => {},
                  shiftKey: false,
                  ctrlKey: true,
                  metaKey: false,
                } as any;
                toggleSelection(fakeEvent, file.id, index);
              }}
              onClick={(e) => e.stopPropagation()}
            />
          </div>
          <div className="file-grid-icon">
            {file.isDirectory ? <AnimatedFolder size="large" /> : getFileIcon(file.name, file.isDirectory, "w-6 h-6")}
          </div>
          {file.isDirectory && entriesMap[file.path] && (
            <div style={{ position: 'absolute', top: 8, left: 8 }} title={entriesMap[file.path].lastSyncTimestamp ? new Date(entriesMap[file.path].lastSyncTimestamp).toLocaleString() : ''}>
              <span className={`h-3 w-3 rounded-full block ${entriesMap[file.path].status === 'SYNCED' ? 'bg-green-500' : entriesMap[file.path].status === 'SYNCING' ? 'bg-blue-500 animate-spin' : entriesMap[file.path].status === 'ERROR' ? 'bg-red-500' : 'bg-gray-400'}`} />
            </div>
          )}          <span className="file-grid-name">{file.name}</span>
          <span className="file-grid-meta">{file.isDirectory ? "Folder" : formatSize(file.size)}</span>
        </div>
      ))}
    </div>
  );
}
