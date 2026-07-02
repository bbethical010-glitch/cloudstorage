import React from "react";
import { motion } from "motion/react";
import { MoreVertical } from "lucide-react";
import { Button } from "../../components/ui/button";
import { FileNode } from "../web/console/types";

export interface FileListMobileProps {
  files: FileNode[];
  getFileIcon: (file: FileNode) => React.ReactNode;
  formatSize: (bytes: number) => string;
  formatDate: (timestamp: number) => string;
  onNavigateFolder: (name: string) => void;
  onSelectFile: (file: FileNode) => void;
  onMoreClick: (e: React.MouseEvent, file: FileNode) => void;
}

export function FileListMobile({
  files,
  getFileIcon,
  formatSize,
  formatDate,
  onNavigateFolder,
  onSelectFile,
  onMoreClick
}: FileListMobileProps) {
  return (
    <>
      {files.map((file, i) => (
        <motion.div
          key={file.id || i}
          initial={{ opacity: 0, y: 12 }}
          animate={{ opacity: 1, y: 0 }}
          transition={{ delay: i * 0.03 }}
          whileTap={{ scale: 0.96 }}
          onClick={() => file.isDirectory ? onNavigateFolder(file.name) : onSelectFile(file)}
        >
          <div className="bg-[var(--surface-frost-white)] border border-[#374151] p-3.5 flex items-center justify-between rounded-2xl active:bg-[#1F2937] transition-colors shadow-sm mb-3">
            <div className="flex items-center gap-4 w-full min-w-0">
              <div className="w-14 h-14 shrink-0 rounded-2xl bg-[var(--surface-frost-white)] flex items-center justify-center border border-[#374151]/50 shadow-inner">
                {getFileIcon(file)}
              </div>
              <div className="min-w-0 flex-1">
                <h3 className="text-sm font-bold truncate text-[#E5E7EB]">{file.name}</h3>
                <div className="flex items-center gap-1.5 mt-1">
                  <span className="text-[10px] text-[#9CA3AF] font-medium">{file.isDirectory ? "Folder" : formatSize(file.size)}</span>
                  <span className="w-1 h-1 rounded-full bg-[#4B5563]" />
                  <span className="text-[10px] text-[#9CA3AF] font-medium">{formatDate(file.lastModified)}</span>
                </div>
              </div>
              <Button variant="ghost" size="icon" className="shrink-0 h-10 w-10 text-[#4B5563] hover:text-[#E5E7EB] hover:bg-[#1F2937] rounded-xl" onClick={(e) => onMoreClick(e, file)}>
                <MoreVertical className="w-4 h-4" />
              </Button>
            </div>
          </div>
        </motion.div>
      ))}
    </>
  );
}
