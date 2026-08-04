import React from "react";
import { FileNode } from "./types";
import {
  Download,
  Trash2,
  MoreVertical,
  Eye,
  FileEdit,
  Move,
  FolderX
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
  handleBulkAction: (type: 'move' | 'delete', dest?: string) => void;
}

export function FileList(props: FileListProps) {
  const {
    viewMode,
    filteredAndSortedFiles,
    selectedFile,
    selectedFiles,
    sortField,
    sortDirection,
    userRole,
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
    handleBulkAction
  } = props;
  const canRename = userRole === 'EDITOR' || userRole === 'MANAGER' || userRole === 'OWNER';
  const canDelete = userRole === 'MANAGER' || userRole === 'OWNER';

  if (viewMode === 'grid') {
    return (
      <div className="grid grid-cols-2 sm:grid-cols-3 md:grid-cols-4 lg:grid-cols-5 gap-4 p-4">
        {filteredAndSortedFiles.map((file, index) => (
          <div
            key={file.id}
            className={`group relative flex flex-col items-center justify-center p-4 border rounded-xl cursor-pointer transition-all duration-300 ${selectedFile?.id === file.id ? "border-primary bg-primary/5 shadow-md shadow-primary/10" : "border-border bg-glass backdrop-blur-md hover:bg-surface-hover hover:shadow-md"} ${selectedFiles.has(file.id) ? "ring-2 ring-primary ring-offset-1 ring-offset-background" : ""}`}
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
            <div className="mb-3 transition-transform duration-300 group-hover:scale-110">
              {file.isDirectory ? <AnimatedFolder size="large" /> : getFileIcon(file.name, file.isDirectory, "w-12 h-12")}
            </div>
            <span className="text-sm font-medium text-center truncate w-full text-foreground">{file.name}</span>
            <span className="text-xs text-muted-foreground mt-1 font-mono">{file.isDirectory ? "—" : formatSize(file.size)}</span>
          </div>
        ))}
      </div>
    );
  }

  return (
    <div className="glass-panel overflow-hidden">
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
          </tr>
        </thead>
        <tbody>
          {filteredAndSortedFiles.map((file, index) => {
            const category = getFileBadgeCategory(file);
            const isPreviewable = ['image', 'video', 'pdf'].includes(category);

            return (
              <tr
                key={file.id}
                className={`group border-b border-border hover:bg-surface-hover cursor-pointer transition-colors ${selectedFile?.id === file.id ? "bg-primary/5" : ""} ${selectedFiles.has(file.id) ? "bg-primary/10" : ""} ${isPreviewable ? "cursor-zoom-in" : ""}`}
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
                    <div className="flex items-center gap-3">
                      <input
                        type="checkbox"
                        className="h-3.5 w-3.5 rounded border-border bg-surface text-primary focus:ring-primary opacity-0 group-hover:opacity-100 transition-opacity"
                        style={{ opacity: selectedFiles.has(file.id) ? 1 : undefined }}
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
                    </div>
                    <span className="text-sm font-medium text-foreground truncate max-w-[200px] md:max-w-xs">{file.name}</span>
                    <span className={`px-2 py-0.5 rounded-full text-[10px] font-semibold tracking-wider ${getFileBadgeCategory(file)} hidden sm:inline-block`}>{getFileKindLabel(file)}</span>
                    
                    <div className="flex gap-1 ml-auto opacity-0 group-hover:opacity-100 transition-opacity">
                      <button
                        className="p-1.5 rounded-md hover:bg-surface transition-colors text-muted-foreground hover:text-primary"
                        title={file.isDirectory ? "Download folder as ZIP" : "Download file"}
                        onClick={(e: React.MouseEvent) => {
                          e.stopPropagation();
                          handleDownload(file);
                        }}
                      >
                        <Download className="w-4 h-4" />
                      </button>
                      {canDelete && (
                        <button
                          className="p-1.5 rounded-md hover:bg-destructive/10 transition-colors text-muted-foreground hover:text-destructive"
                          title={file.isDirectory ? "Delete folder" : "Delete file"}
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            setDeleteCandidate(file);
                          }}
                        >
                          <Trash2 className="w-4 h-4" />
                        </button>
                      )}
                    </div>

                    <DropdownMenu>
                      <DropdownMenuTrigger asChild onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                        <button className="p-1.5 rounded-md hover:bg-surface transition-colors ml-1 text-muted-foreground hover:text-foreground">
                          <MoreVertical className="w-4 h-4" />
                        </button>
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end" className="bg-glass border-border text-foreground w-48 shadow-lg backdrop-blur-md" onClick={(e: React.MouseEvent) => e.stopPropagation()}>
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
                <td className="p-3 text-sm text-muted-foreground font-mono">{file.isDirectory ? "—" : formatSize(file.size)}</td>
                <td className="p-3 text-sm text-muted-foreground">{formatDate(file.lastModified)}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}
