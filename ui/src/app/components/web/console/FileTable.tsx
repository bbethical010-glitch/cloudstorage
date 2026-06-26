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

export interface FileViewProps {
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

export function FileTable(props: FileViewProps) {
  const {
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

  return (
    <div className="table-container rounded-md border border-charcoal-ink bg-frost-white/50 overflow-hidden shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px]">
      <table className="file-table">
        <thead>
          <tr style={{ borderBottom: "1px solid var(--color-charcoal-ink)" }}>
            <th
              className="col-name"
              style={{ textAlign: "left", fontSize: "11px", letterSpacing: "0.12em", color: "var(--color-charcoal-ink)", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
              onClick={() => toggleSort("name")}
            >
              <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
                <input
                  type="checkbox"
                  className="h-3 w-3 rounded border-charcoal-ink bg-frost-white"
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
              className="col-size"
              style={{ fontSize: "11px", letterSpacing: "0.12em", color: "var(--color-charcoal-ink)", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
              onClick={() => toggleSort("size")}
            >
              SIZE {sortField === "size" && (sortDirection === "asc" ? "↑" : "↓")}
            </th>
            <th
              className="col-modified"
              style={{ fontSize: "11px", letterSpacing: "0.12em", color: "var(--color-charcoal-ink)", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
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
                className={`file-row ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""} ${isPreviewable ? "cursor-zoom-in" : ""}`}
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
                <td className="col-name">
                  <div style={{ display: "flex", alignItems: "center", gap: "10px" }}>
                    <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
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
                      <div className={`file-icon-wrap ${file.isDirectory ? "folder-icon" : ""}`}>
                        {file.isDirectory ? <AnimatedFolder size="small" /> : getFileIcon(file.name, file.isDirectory, "w-4 h-4")}
                      </div>
                    </div>
                    <span style={{ fontSize: "13px", color: "var(--color-charcoal-ink)", flex: 1 }}>{file.name}</span>
                    <span className={`file-type-badge ${getFileBadgeCategory(file)}`}>{getFileKindLabel(file)}</span>
                    <div className="row-actions">
                      <button
                        className="p-1 rounded hover:bg-charcoal-ink/10 transition-colors"
                        title={file.isDirectory ? "Download folder as ZIP" : "Download file"}
                        onClick={(e: React.MouseEvent) => {
                          e.stopPropagation();
                          handleDownload(file);
                        }}
                      >
                        <Download className="w-3.5 h-3.5 text-[var(--color-sky-crayon)]" />
                      </button>
                      {canDelete && (
                        <button
                          className="p-1 rounded hover:bg-charcoal-ink/10 transition-colors"
                          title={file.isDirectory ? "Delete folder" : "Delete file"}
                          onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            setDeleteCandidate(file);
                          }}
                        >
                          <Trash2 className="w-3.5 h-3.5 text-[var(--color-coral-sketch)]" />
                        </button>
                      )}
                    </div>

                    {/* Per-row action menu */}
                    <DropdownMenu>
                      <DropdownMenuTrigger asChild onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                        <button className="p-1 rounded hover:bg-charcoal-ink/10 transition-colors" style={{ marginLeft: 4 }}>
                          <MoreVertical className="w-3.5 h-3.5 text-[var(--color-pencil-gray)]" />
                        </button>
                      </DropdownMenuTrigger>
                      <DropdownMenuContent align="end" className="bg-frost-white border-charcoal-ink text-charcoal-ink w-52" onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                        <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); setSelectedFile(file); }}>
                          <Eye className="w-3.5 h-3.5" /> Preview
                        </DropdownMenuItem>
                        {/* Download */}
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

                            <DropdownMenuSeparator className="bg-charcoal-ink" />

                            {/* Delete */}
                            <DropdownMenuItem
                              className="gap-2 text-xs text-[var(--color-coral-sketch)]"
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
                <td className="col-size">{file.isDirectory ? "—" : formatSize(file.size)}</td>
                <td className="col-modified">{formatDate(file.lastModified)}</td>
              </tr>
            );
          })}
        </tbody>
      </table>
    </div>
  );
}