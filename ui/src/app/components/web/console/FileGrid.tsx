import React from "react";
import { FileNode } from "./types";
import { FileViewProps } from "./FileTable";

export function FileGrid(props: FileViewProps) {
  const {
    filteredAndSortedFiles,
    selectedFile,
    selectedFiles,
    toggleSelection,
    navigateTo,
    setSelectedFile,
    getFileIcon,
    AnimatedFolder,
    formatSize
  } = props;

  return (
    <div className="file-grid">
      {filteredAndSortedFiles.map((file, index) => (
        <div
          key={file.id}
          className={`file-grid-item ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""}`}
          onClick={(e) => {
            if (e.ctrlKey || e.metaKey) {
              toggleSelection(e, file.id, index);
            } else if (file.isDirectory) {
              navigateTo(file.path);
            } else {
              setSelectedFile(file);
            }
          }}
        >
          <div style={{ position: "absolute", top: 8, right: 8, zIndex: 10 }}>
            <input
              type="checkbox"
              className="h-3 w-3 rounded border-charcoal-ink bg-frost-white"
              checked={selectedFiles.has(file.id)}
              onChange={(e) => {
                const fakeEvent = {
                  stopPropagation: () => {},
                  shiftKey: false,
                  ctrlKey: false,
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
          <span className="file-grid-name">{file.name}</span>
          <span className="file-grid-meta">{formatSize(file.size)}</span>
        </div>
      ))}
    </div>
  );
}