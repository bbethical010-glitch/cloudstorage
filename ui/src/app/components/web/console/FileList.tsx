import React from "react";
import { FileNode } from "./types";
import {
  Download,
  Trash2,
  MoreVertical,
  Eye,
  FileEdit,
  Move,
  FolderX,
  Share2,
  FolderOpen,
  RefreshCw
} from "lucide-react";
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from "../../ui/dropdown-menu";

export interface FileListProps {
  viewMode: 'list' | 'grid';
  filteredAndSortedFiles: FileNode[];
  selectedFile: FileNode | null;
  selectedFiles: Set<string>;
  sortField: "name" | "size" | "lastModified" | "type";
  sortDirection: "asc" | "desc";
  userRole: string;
  entriesMap?: Record<string, { status: string; lastSyncTimestamp?: number }>;
  toggleSort: (field: "name" | "size" | "lastModified" | "type") => void;
  setSelectedFiles: (files: Set<string>) => void;
  clearSelection: () => void;
  toggleSelection: (e: React.MouseEvent | any, fileId: string, index: number) => void;
  navigateTo: (path: string) => void;
  setSelectedFile: (file: FileNode | null) => void;
  getFileBadgeCategory: (file: FileNode) => string;
  getFileKindLabel: (file: FileNode) => string;
  getFileIcon: (fileName: string, isDirectory: boolean, className?: string) => React.ReactNode;
  AnimatedFolder: React.FC<{ size?: "small" | "large" }>;
  formatSize: (bytes: number | undefined) => string;
  formatDate: (ms: number | undefined) => string;
  handleDownload: (file: FileNode) => void;
  setDeleteCandidate: (file: FileNode | null) => void;
  setRenameCandidate: (file: FileNode | null) => void;
  handleShareCandidate?: (file: FileNode) => void;
  handleToggleSync?: (path: string) => void;
  handleBulkAction: (type: 'move' | 'delete', dest?: string) => void;
}

const relativeTime = (ts?: number) => {
  if (!ts) return 'never';
  const diff = Math.floor((Date.now() - ts) / 1000);
  if (diff < 60) return 'just now';
  if (diff < 3600) return `${Math.floor(diff / 60)} min ago`;
  return `${Math.floor(diff / 3600)} hr ago`;
};

export function FileList(props: FileListProps) {
  const {
    viewMode,
    filteredAndSortedFiles,
    selectedFile,
    selectedFiles,
    sortField,
    sortDirection,
    userRole,
    entriesMap,
    toggleSort,
    setSelectedFiles,
    clearSelection,
    toggleSelection,
    navigateTo,
    setSelectedFile,
    getFileBadgeCategory,
    getFileKindLabel,
    getFileIcon,
    AnimatedFolder,
    formatSize,
    formatDate,
    handleDownload,
    setDeleteCandidate,
    setRenameCandidate,
    handleShareCandidate,
    handleToggleSync,
    handleBulkAction
  } = props;
  const canRename = userRole === 'EDITOR' || userRole === 'MANAGER' || userRole === 'OWNER';
  const canDelete = userRole === 'MANAGER' || userRole === 'OWNER';

  const getSyncDot = (syncInfo?: { status: string; lastSyncTimestamp?: number }) => {
    if (!syncInfo) return null;
    const s = (syncInfo.status || '').toUpperCase();
    let bg = 'bg-gray-400';
    if (s === 'SYNCED') bg = 'bg-green-500';
    else if (s === 'SYNCING') bg = 'bg-blue-500 animate-spin';
    else if (s === 'ERROR') bg = 'bg-red-500';

    const tooltip = `Last sync: ${relativeTime(syncInfo.lastSyncTimestamp)}`;

    return (
      <span 
        title={tooltip} 
        className={`ml-2 inline-block h-2.5 w-2.5 rounded-full ${bg} shrink-0 cursor-help`} 
      />
    );
  };

  if (viewMode === 'grid') {
    return (
      <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4 p-4">
        {filteredAndSortedFiles.map((file, index) => (
          <div
            key={file.id}
            className={`group relative flex flex-col items-center justify-center p-4 border border-[var(--esc-border)] rounded-[24px] cursor-pointer transition-all duration-200 active:scale-[0.96] ${selectedFile?.id === file.id ? "border-[var(--esc-primary)] bg-[var(--esc-secondary)]/30" : "bg-[var(--esc-surface)] hover:bg-[var(--esc-surface-hover)] shadow-sm"} ${selectedFiles.has(file.id) ? "ring-2 ring-[var(--esc-primary)] ring-offset-1 ring-offset-[var(--esc-canvas)]" : ""}`}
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
                className="h-4 w-4 rounded border-border bg-surface text-primary focus:ring-primary"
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
            <div className="mb-3 transition-transform duration-300 group-hover:scale-110 flex items-center gap-1">
              {file.isDirectory ? <AnimatedFolder size="large" /> : getFileIcon(file.name, file.isDirectory, "w-12 h-12")}
              {file.isDirectory && getSyncDot(entriesMap?.[file.path])}
            </div>
            <span className="text-sm font-medium text-center truncate w-full text-foreground">{file.name}</span>
            <span className="text-xs text-muted-foreground mt-1 font-mono">{file.isDirectory ? "—" : formatSize(file.size)}</span>
          </div>
        ))}
      </div>
    );
  }

  return (
    <div className="esc-table-card">
      <table className="file-table w-full">
        <thead>
          <tr className="border-b border-border bg-surface/30">
            <th
              className="p-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider cursor-pointer hover:text-foreground transition-colors"
              onClick={() => toggleSort("name")}
            >
              <div className="flex items-center gap-3">
                <input
                  type="checkbox"
                  className="h-3.5 w-3.5 rounded border-border bg-surface text-primary focus:ring-primary"
                  checked={selectedFiles.size > 0 && filteredAndSortedFiles.every(f => selectedFiles.has(f.id))}
                  onChange={(e) => {
                    if (e.target.checked) {
                      setSelectedFiles(new Set(filteredAndSortedFiles.map(f => f.id)));
                    } else {
                      clearSelection();
                    }
                  }}
                  onClick={(e) => e.stopPropagation()}
                />
                NAME {sortField === "name" && (sortDirection === "asc" ? "↑" : "↓")}
              </div>
            </th>
            <th
              className="p-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider cursor-pointer hover:text-foreground transition-colors"
              onClick={() => toggleSort("size")}
            >
              SIZE {sortField === "size" && (sortDirection === "asc" ? "↑" : "↓")}
            </th>
            <th
              className="p-3 text-left text-xs font-semibold text-muted-foreground uppercase tracking-wider cursor-pointer hover:text-foreground transition-colors"
              onClick={() => toggleSort("lastModified")}
            >
              MODIFIED {sortField === "lastModified" && (sortDirection === "asc" ? "↑" : "↓")}
            </th>
            <th className="p-3 text-right text-xs font-semibold text-muted-foreground uppercase tracking-wider">
              ACTIONS
            </th>
          </tr>
        </thead>
        <tbody>
          {filteredAndSortedFiles.map((file, index) => {
            const category = getFileBadgeCategory(file);
            const isPreviewable = ['image', 'video', 'pdf'].includes(category);
            const syncInfo = entriesMap?.[file.path];

            return (
              <tr
                key={file.id}
                className={`esc-file-row group border-b border-border hover:bg-[var(--esc-surface-hover)] cursor-pointer transition-colors ${selectedFile?.id === file.id ? "bg-primary/5" : ""} ${selectedFiles.has(file.id) ? "bg-primary/10" : ""}`}
                onClick={(e) => {
                  if (e.ctrlKey || e.metaKey) {
                    toggleSelection(e, file.id, index);
                  } else if (file.isDirectory) {
                    navigateTo(file.path);
                  } else {
                    setSelectedFile(file);
                  }
                }}
                onDoubleClick={() => {
                  if (file.isDirectory) navigateTo(file.path);
                  else setSelectedFile(file);
                }}
              >
                <td className="p-3">
                  <div className="flex items-center gap-3">
                    <input
                      type="checkbox"
                      className="h-3.5 w-3.5 rounded border-border bg-surface text-primary focus:ring-primary"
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
                    <div className="flex-shrink-0">
                      {file.isDirectory ? <AnimatedFolder size="small" /> : getFileIcon(file.name, file.isDirectory, "w-5 h-5")}
                    </div>
                    <span className="text-sm font-medium text-foreground truncate max-w-[200px] md:max-w-xs">{file.name}</span>
                    {file.isDirectory && getSyncDot(syncInfo)}
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold tracking-wider ${getFileBadgeCategory(file)} hidden sm:inline-block ml-2`}>
                      {getFileKindLabel(file)}
                    </span>
                  </div>
                </td>
                <td className="p-3 text-sm text-muted-foreground font-mono">{file.isDirectory ? "—" : formatSize(file.size)}</td>
                <td className="p-3 text-sm text-muted-foreground">{formatDate(file.lastModified)}</td>
                <td className="py-0 px-4 align-middle text-right">
                  {/* Always-visible Action Buttons */}
                  <div className="esc-row-actions flex justify-end items-center gap-1">
                    {file.isDirectory ? (
                      <>
                        <button
                          className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-primary"
                          title="Open folder"
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            navigateTo(file.path);
                          }}
                        >
                          <FolderOpen className="w-4 h-4" />
                        </button>
                        <button
                          className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-primary"
                          title="Share link"
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            if (handleShareCandidate) handleShareCandidate(file);
                          }}
                        >
                          <Share2 className="w-4 h-4" />
                        </button>
                        <button
                          className={`p-1.5 rounded-md transition-colors ${syncInfo ? 'text-primary bg-primary/10 hover:bg-primary/20' : 'text-muted-foreground hover:bg-surface hover:text-foreground'}`}
                          title={syncInfo ? "Disable sync" : "Enable folder sync"}
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            if (handleToggleSync) handleToggleSync(file.path);
                          }}
                        >
                          <RefreshCw className="w-4 h-4" />
                        </button>
                        {canDelete && (
                          <button
                            className="p-1.5 rounded-md hover:bg-destructive/10 transition-colors text-muted-foreground hover:text-destructive"
                            title="Delete folder"
                            onClick={(e: React.MouseEvent) => {
                              e.stopPropagation();
                              setDeleteCandidate(file);
                            }}
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </>
                    ) : (
                      <>
                        <button
                          className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-primary"
                          title="Download file"
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            handleDownload(file);
                          }}
                        >
                          <Download className="w-4 h-4" />
                        </button>
                        <button
                          className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-accent"
                          title="Preview"
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            setSelectedFile(file);
                          }}
                        >
                          <Eye className="w-4 h-4" />
                        </button>
                        <button
                          className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-primary"
                          title="Share link"
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            if (handleShareCandidate) handleShareCandidate(file);
                          }}
                        >
                          <Share2 className="w-4 h-4" />
                        </button>
                        {canDelete && (
                          <button
                            className="p-1.5 rounded-md hover:bg-destructive/10 transition-colors text-muted-foreground hover:text-destructive"
                            title="Delete file"
                            onClick={(e: React.MouseEvent) => {
                              e.stopPropagation();
                              setDeleteCandidate(file);
                            }}
                          >
                            <Trash2 className="w-4 h-4" />
                          </button>
                        )}
                      </>
                    )}

                    <DropdownMenu>
                      <DropdownMenuTrigger asChild onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                        <button className="p-1.5 rounded-md hover:bg-surface transition-colors ml-0.5 text-muted-foreground hover:text-foreground">
                          <MoreVertical className="w-4 h-4" />
                        </button>
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end" className="bg-[var(--esc-surface)] border border-[var(--esc-border)] text-[var(--esc-text)] w-48 shadow-lg rounded-xl" onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                        <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); setSelectedFile(file); }}>
                          <Eye className="w-3.5 h-3.5" /> Preview
                        </DropdownMenuItem>
                        <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); handleDownload(file); }}>
                          <Download className="w-3.5 h-3.5" /> {file.isDirectory ? "Download as ZIP" : "Download"}
                        </DropdownMenuItem>
                        {canRename && (
                          <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); setRenameCandidate(file); }}>
                            <FileEdit className="w-3.5 h-3.5" /> Rename
                          </DropdownMenuItem>
                        )}
                        {canDelete && (
                          <>
                            <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => {
                              e.stopPropagation();
                              const dest = prompt("Enter destination folder path (e.g. Documents):");
                              if (dest !== null) {
                                setSelectedFiles(new Set([file.id]));
                                handleBulkAction('move', dest);
                              }
                            }}>
                              <Move className="w-3.5 h-3.5" /> Move
                            </DropdownMenuItem>
                            <DropdownMenuSeparator className="bg-border" />
                            <DropdownMenuItem
                              className="gap-2 text-xs text-destructive focus:bg-destructive/10 focus:text-destructive"
                              onClick={(e: React.MouseEvent) => {
                                e.stopPropagation();
                                setDeleteCandidate(file);
                              }}
                            >
                              {file.isDirectory ? <FolderX className="w-3.5 h-3.5" /> : <Trash2 className="w-3.5 h-3.5" />}
                              {file.isDirectory ? "Delete Folder" : "Delete"}
                            </DropdownMenuItem>
                          </>
                        )}
                      </DropdownMenuContent>
                    </DropdownMenu>
                  </div>
                </td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
