import { useState, useCallback, useEffect } from "react";
import { FileNode } from "../../components/web/console/types";
import { toast } from "sonner";
import type { P2PResponse } from "../p2pTransport";
import { useFileMutations } from "../api/useFiles";

interface UseFileActionsProps {
  apiFetch: (endpoint: string, options?: RequestInit) => Promise<Response | P2PResponse>;
  currentPath: string;
  refreshFiles: () => void;
  loadStorageStats: () => void;
  selectedFile: FileNode | null;
  setSelectedFile: (file: FileNode | null) => void;
  clearSelection: () => void;
  filteredAndSortedFiles: FileNode[];
  selectedFiles: Set<string>;
  webrtc: {
    isDataChannelReady: boolean;
    transport: {
      ready: boolean;
      downloadFile: (path: string, fileName: string, onProgress: (bytes: number) => void) => Promise<Blob | null>;
    } | null;
  };
  isLocalSession: boolean;
}

function errorMessage(error: unknown, fallback: string): string {
  return error instanceof Error && error.message ? error.message : fallback;
}

export function useFileActions({
  apiFetch,
  currentPath,
  refreshFiles,
  loadStorageStats,
  selectedFile,
  setSelectedFile,
  clearSelection,
  filteredAndSortedFiles,
  selectedFiles,
  webrtc,
  isLocalSession,
}: UseFileActionsProps) {
  const [deleteCandidate, setDeleteCandidate] = useState<FileNode | null>(null);
  const [renameCandidate, setRenameCandidate] = useState<FileNode | null>(null);
  const [isCreateFolderOpen, setIsCreateFolderOpen] = useState(false);
  const [bulkAction, setBulkAction] = useState<{ type: "move" | "delete"; items: FileNode[] } | null>(null);
  const [skipDeleteConfirm, setSkipDeleteConfirm] = useState(
    () => localStorage.getItem("cloud_storage_skip_delete_confirm") === "true"
  );

  const { deleteMutation, renameMutation, createFolderMutation, moveItemsMutation } = useFileMutations(apiFetch);

  useEffect(() => {
    localStorage.setItem("cloud_storage_skip_delete_confirm", String(skipDeleteConfirm));
  }, [skipDeleteConfirm]);

  const saveBlob = useCallback((blob: Blob, fileName: string) => {
    const url = URL.createObjectURL(blob);
    const anchor = document.createElement("a");
    anchor.href = url;
    anchor.download = fileName;
    document.body.appendChild(anchor);
    try {
      anchor.click();
    } finally {
      document.body.removeChild(anchor);
      window.setTimeout(() => URL.revokeObjectURL(url), 0);
    }
  }, []);

  const requestMediaToken = useCallback(async (path: string): Promise<string> => {
    const response = await apiFetch(`/api/media/token?path=${encodeURIComponent(path)}`);
    if (!response.ok) {
      throw new Error(`Download authorization failed (HTTP ${response.status})`);
    }
    const payload: unknown = await response.json();
    if (!payload || typeof payload !== "object" || typeof (payload as { token?: unknown }).token !== "string") {
      throw new Error("Download authorization returned no media token");
    }
    const token = (payload as { token: string }).token.trim();
    if (!token) throw new Error("Download authorization returned an empty media token");
    return token;
  }, [apiFetch]);

  const downloadRelay = useCallback(async (endpoint: string, fileName: string, tokenPath: string) => {
    const token = await requestMediaToken(tokenPath);
    const separator = endpoint.includes("?") ? "&" : "?";
    const response = await apiFetch(`${endpoint}${separator}token=${encodeURIComponent(token)}`, { method: "GET" });
    if (!response.ok) {
      throw new Error(`Download failed (HTTP ${response.status})`);
    }
    const blob = await response.blob();
    if (!(blob instanceof Blob)) throw new Error("Download returned no file bytes");
    saveBlob(blob, fileName);
  }, [apiFetch, requestMediaToken, saveBlob]);

  const handleDelete = useCallback(
    async (file: FileNode) => {
      try {
        const path = file.path || (currentPath ? `${currentPath}/${file.originalName || file.name}` : (file.originalName || file.name));
        await deleteMutation.mutateAsync({ path });
        toast.success(file.isDirectory ? "Folder deleted" : "File deleted");
        if (selectedFile?.id === file.id) setSelectedFile(null);
        refreshFiles();
        loadStorageStats();
      } catch (error: unknown) {
        toast.error(errorMessage(error, "Failed to delete"));
      }
    },
    [currentPath, selectedFile, setSelectedFile, refreshFiles, loadStorageStats, deleteMutation]
  );

  const handleRename = useCallback(
    async (file: FileNode, newName: string) => {
      if (!newName || newName === file.name) return;
      try {
        await renameMutation.mutateAsync({ path: currentPath, id: file.originalName || file.name, newName });
        toast.success("Renamed successfully");
        if (selectedFile?.id === file.id) setSelectedFile({ ...file, name: newName });
        refreshFiles();
      } catch (error: unknown) {
        toast.error(errorMessage(error, "Failed to rename"));
      }
    },
    [currentPath, selectedFile, setSelectedFile, refreshFiles, renameMutation]
  );

  const handleCreateFolder = useCallback(
    async (name: string) => {
      if (!name) return;
      try {
        await createFolderMutation.mutateAsync({ path: currentPath, name });
        toast.success("Folder created!");
        refreshFiles();
      } catch (error: unknown) {
        toast.error(errorMessage(error, "Failed to create folder"));
      }
    },
    [currentPath, refreshFiles, createFolderMutation]
  );

  const handleBulkAction = useCallback(
    async (action: "delete" | "move", destPath = "") => {
      const selected = filteredAndSortedFiles.filter((f) => selectedFiles.has(f.id));

      try {
        if (action === "move") {
          const paths = selected.map((f) => (currentPath ? `${currentPath}/${f.originalName || f.name}` : (f.originalName || f.name)));
          await moveItemsMutation.mutateAsync({ paths, destination: destPath });
          toast.success("Items moved!");
        } else {
          // Fallback or use multiple deletes
          for (const f of selected) {
            const path = currentPath ? `${currentPath}/${f.originalName || f.name}` : (f.originalName || f.name);
            await deleteMutation.mutateAsync({ path });
          }
          toast.success("Items deleted!");
        }
        clearSelection();
        refreshFiles();
      } catch (error: unknown) {
        toast.error(errorMessage(error, `Bulk ${action} failed`));
      }
    },
    [currentPath, filteredAndSortedFiles, selectedFiles, clearSelection, refreshFiles, moveItemsMutation, deleteMutation]
  );

  const handleBulkDelete = useCallback(() => {
    const items = filteredAndSortedFiles.filter((f) => selectedFiles.has(f.id));
    setBulkAction({ type: "delete", items });
  }, [filteredAndSortedFiles, selectedFiles]);

  const handleBulkMove = useCallback(() => {
    const items = filteredAndSortedFiles.filter((f) => selectedFiles.has(f.id));
    setBulkAction({ type: "move", items });
  }, [filteredAndSortedFiles, selectedFiles]);

  const handleFolderDownload = useCallback(
    async (file: FileNode) => {
      if (!file.isDirectory) return;
      const endpoint = `/api/download-folder?path=${encodeURIComponent(file.path || file.originalName || file.name)}`;

      if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
        toast.info(`Downloading "${file.name}" as ZIP via P2P...`);
        try {
          const blob = await webrtc.transport.downloadFile(endpoint, `${file.name}.zip`, (bytes: number) => {
            // Progress can be tracked here
          });
          if (!blob) throw new Error("P2P folder download completed without file bytes");
          saveBlob(blob, `${file.name}.zip`);
          toast.success("Folder download complete");
        } catch (err) {
          toast.error("P2P folder download failed");
          console.error(err);
        }
        return;
      }

      try {
        await downloadRelay(endpoint, `${file.name}.zip`, file.path || file.originalName || file.name);
        toast.info(`Downloading "${file.name}" as ZIP...`);
      } catch (err) {
        toast.error("Folder download failed");
        console.error(err);
      }
    },
    [downloadRelay, saveBlob, webrtc, isLocalSession]
  );

  const handleBulkDownload = useCallback(async () => {
    const items = filteredAndSortedFiles
      .filter((f) => selectedFiles.has(f.id))
      .map((f) => ({ path: currentPath, name: f.originalName || f.name }));

    const endpoint = `/api/download_bulk?items=${encodeURIComponent(JSON.stringify(items))}`;

    if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
      toast.info("Bulk download via P2P started...");
      try {
        const zipName = `archive-${Date.now()}.zip`;
          const blob = await webrtc.transport.downloadFile(endpoint, zipName, (bytes: number) => {
            // Progress can be tracked here
          });
          if (!blob) throw new Error("P2P bulk download completed without file bytes");
          saveBlob(blob, zipName);
          toast.success("Bulk download complete");
          clearSelection();
      } catch (err) {
        toast.error("P2P bulk download failed");
        console.error(err);
      }
      return;
    }

    try {
      await downloadRelay(endpoint, `archive-${Date.now()}.zip`, currentPath || "/");
      toast.info("Bulk download started");
      clearSelection();
    } catch (err) {
      toast.error("Bulk download failed");
      console.error(err);
    }
  }, [filteredAndSortedFiles, selectedFiles, currentPath, webrtc, isLocalSession, downloadRelay, saveBlob, clearSelection]);

  const handleDownload = useCallback(
    async (file: FileNode) => {
      const endpoint = file.isDirectory
        ? `/api/download-folder?path=${encodeURIComponent(file.path || file.originalName || file.name)}`
        : `/api/file-content?path=${encodeURIComponent(file.path || file.originalName || file.name)}&download=true`;

      const triggerRelayDownload = async () => {
        await downloadRelay(endpoint, file.isDirectory ? `${file.name}.zip` : file.name, file.path || file.originalName || file.name);
        toast.info(file.isDirectory ? `Downloading "${file.name}" as ZIP...` : "Download started");
      };

      if (webrtc.isDataChannelReady && webrtc.transport?.ready && !isLocalSession) {
        toast.info(`Downloading "${file.name}" via P2P...`);
        try {
          const blob = await webrtc.transport.downloadFile(endpoint, file.isDirectory ? `${file.name}.zip` : file.name, (bytes: number) => {
            // Progress can be tracked here
          });
          if (!blob) throw new Error("P2P download completed without file bytes");
          saveBlob(blob, file.isDirectory ? `${file.name}.zip` : file.name);
          toast.success("Download complete");
        } catch (err) {
          console.error('[Download] P2P failed, falling back to relay:', err);
          toast.warning("P2P download failed, trying relay...");
          try {
            await triggerRelayDownload();
          } catch (relayError) {
            toast.error("Download failed");
            console.error(relayError);
          }
        }
        return;
      }

      try {
        await triggerRelayDownload();
      } catch (err) {
        toast.error("Download failed");
        console.error(err);
      }
    },
    [downloadRelay, saveBlob, webrtc, isLocalSession]
  );

  return {
    deleteCandidate,
    setDeleteCandidate,
    renameCandidate,
    setRenameCandidate,
    isCreateFolderOpen,
    setIsCreateFolderOpen,
    bulkAction,
    setBulkAction,
    skipDeleteConfirm,
    setSkipDeleteConfirm,
    handleDelete,
    handleRename,
    handleCreateFolder,
    handleBulkAction,
    handleBulkDelete,
    handleBulkMove,
    handleFolderDownload,
    handleBulkDownload,
    handleDownload,
  };
}
