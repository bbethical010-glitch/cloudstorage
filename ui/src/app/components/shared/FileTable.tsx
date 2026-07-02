import React from "react";
import { Download, Trash2, MoreVertical, Eye, FileEdit, Move, FolderX } from "lucide-react";
import { FileNode } from "../web/console/types";
import { AnimatedFolder } from "./UIUtils";
import {
  DropdownMenu,
  DropdownMenuTrigger,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuSeparator,
} from "../../components/ui/dropdown-menu";

export interface FileTableProps {
  files: FileNode[];
  selectedFile: FileNode | null;
  selectedFiles: Set<string>;
  toggleSelection: (e: any, id: string, index: number) => void;
  selectAll: (ids: string[]) => void;
  clearSelection: () => void;
  navigateTo: (path: string) => void;
  setSelectedFile: (file: FileNode) => void;
  getFileIcon: (name: string, isDirectory: boolean, className: string) => React.ReactNode;
  formatSize: (size: number) => string;
  formatDate: (timestamp: number) => string;
  getFileBadgeCategory: (file: FileNode) => string;
  getFileKindLabel: (file: FileNode) => string;
  sortField: "name" | "size" | "lastModified";
  sortDirection: "asc" | "desc";
  toggleSort: (field: "name" | "size" | "lastModified") => void;
  userRole: string;
  handleDownload: (file: FileNode) => void;
  setDeleteCandidate: (file: FileNode) => void;
  handleRename: (file: FileNode) => void;
  handleBulkAction: (action: string, dest?: string) => void;
}

export function FileTable({
  files,
  selectedFile,
  selectedFiles,
  toggleSelection,
  selectAll,
  clearSelection,
  navigateTo,
  setSelectedFile,
  getFileIcon,
  formatSize,
  formatDate,
  getFileBadgeCategory,
  getFileKindLabel,
  sortField,
  sortDirection,
  toggleSort,
  userRole,
  handleDownload,
  setDeleteCandidate,
  handleRename,
  handleBulkAction,
}: FileTableProps) {
  const canRename = userRole === 'EDITOR' || userRole === 'MANAGER' || userRole === 'OWNER';
  const canDelete = userRole === 'MANAGER' || userRole === 'OWNER';

  return (
    <table className="file-table">
      <thead>
        <tr style={{ borderBottom: "1px solid #1C2035" }}>
          <th
            className="col-name"
            style={{ textAlign: "left", fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
            onClick={() => toggleSort("name")}
          >
            <div style={{ display: "flex", alignItems: "center", gap: 8 }}>
              <input
                type="checkbox"
                className="h-3 w-3 rounded border-[#374151] bg-[var(--surface-frost-white)]"
                checked={selectedFiles.size > 0 && files.length > 0 && files.every(f => selectedFiles.has(f.id))}
                onChange={(e) => {
                  if (e.target.checked) {
                    selectAll(files.map(f => f.id));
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
            style={{ fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
            onClick={() => toggleSort("size")}
          >
            SIZE {sortField === "size" && (sortDirection === "asc" ? "↑" : "↓")}
          </th>
          <th
            className="col-modified"
            style={{ fontSize: "11px", letterSpacing: "0.12em", color: "#3A3F58", fontFamily: "JetBrains Mono, monospace", textTransform: "uppercase", fontWeight: 400 }}
            onClick={() => toggleSort("lastModified")}
          >
            MODIFIED {sortField === "lastModified" && (sortDirection === "asc" ? "↑" : "↓")}
          </th>
        </tr>
      </thead>
      <tbody>
        {files.map((file, index) => {
          const category = getFileBadgeCategory(file);
          const isPreviewable = ['image', 'video', 'pdf'].includes(category);

          return (
            <tr
              key={file.id}
              className={`file-row ${selectedFile?.id === file.id ? "selected" : ""} ${selectedFiles.has(file.id) ? "selected-bulk" : ""} ${isPreviewable ? "cursor-zoom-in" : ""}`}
              onClick={(e) => {
                toggleSelection(e, file.id, index);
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
                    <div className={`file-icon-wrap ${file.isDirectory ? "folder-icon" : ""}`}>
                      {file.isDirectory ? <AnimatedFolder size="small" /> : getFileIcon(file.name, file.isDirectory, "w-4 h-4")}
                    </div>
                  </div>
                  <span style={{ fontSize: "13px", color: "#E2E5F0", flex: 1 }}>{file.name}</span>
                  <span className={`file-type-badge ${getFileBadgeCategory(file)}`}>{getFileKindLabel(file)}</span>
                  <div className="row-actions">
                    <button
                      className="p-1 rounded hover:bg-[#1F2937] transition-colors"
                      title={file.isDirectory ? "Download folder as ZIP" : "Download file"}
                      onClick={(e: React.MouseEvent) => {
                        e.stopPropagation();
                        handleDownload(file);
                      }}
                    >
                      <Download className="w-3.5 h-3.5 text-[#60A5FA]" />
                    </button>
                    {canDelete && (
                      <button
                        className="p-1 rounded hover:bg-[#1F2937] transition-colors"
                        title={file.isDirectory ? "Delete folder" : "Delete file"}
                        onClick={(e: React.MouseEvent) => {
                          e.stopPropagation();
                          setDeleteCandidate(file);
                        }}
                      >
                        <Trash2 className="w-3.5 h-3.5 text-[#EF4444]" />
                      </button>
                    )}
                  </div>

                  {/* Per-row action menu */}
                  <DropdownMenu>
                    <DropdownMenuTrigger asChild onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                      <button className="p-1 rounded hover:bg-[#1F2937] transition-colors" style={{ marginLeft: 4 }}>
                        <MoreVertical className="w-3.5 h-3.5 text-[#6B7280]" />
                      </button>
                    </DropdownMenuTrigger>
                    <DropdownMenuContent align="end" className="bg-[var(--surface-frost-white)] border-[#1F2937] text-[#E5E7EB] w-52" onClick={(e: React.MouseEvent) => e.stopPropagation()}>
                      <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); setSelectedFile(file); }}>
                        <Eye className="w-3.5 h-3.5" /> Preview
                      </DropdownMenuItem>
                      <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); handleDownload(file); }}>
                        <Download className="w-3.5 h-3.5" /> {file.isDirectory ? "Download as ZIP" : "Download"}
                      </DropdownMenuItem>

                      {canRename && (
                        <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => { e.stopPropagation(); handleRename(file); }}>
                          <FileEdit className="w-3.5 h-3.5" /> Rename
                        </DropdownMenuItem>
                      )}

                      {canDelete && (
                        <>
                          <DropdownMenuItem className="gap-2 text-xs" onClick={(e: React.MouseEvent) => {
                            e.stopPropagation();
                            const dest = prompt("Enter destination folder path (e.g. Documents):");
                            if (dest !== null) {
                              selectAll([file.id]);
                              handleBulkAction('move', dest);
                            }
                          }}>
                            <Move className="w-3.5 h-3.5" /> Move
                          </DropdownMenuItem>

                          <DropdownMenuSeparator className="bg-[#1F2937]" />

                          {/* Delete */}
                          <DropdownMenuItem
                            className="gap-2 text-xs text-[#EF4444]"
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
  );
}
