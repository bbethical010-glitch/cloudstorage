import { useState, useCallback, useMemo, useEffect } from "react";
import type { FileNode } from "../../components/web/console/types";
import type { P2PResponse } from "../p2pTransport";
import { toast } from "sonner";
import { useFilesQuery, useStorageStatsQuery } from "../api/useFiles";
import { useFileStore } from "../../stores/useFileStore";

interface UseFileBrowserProps {
  activeTab: string;
  canUseNodeApi: boolean;
  apiFetch: (endpoint: string, options?: RequestInit) => Promise<Response | P2PResponse>;
}

export function useFileBrowser({
  activeTab,
  canUseNodeApi,
  apiFetch,
}: UseFileBrowserProps) {
  const currentPath = useFileStore((state) => state.currentPath);
  const setFiles = useFileStore((state) => state.setFiles);
  
  const [selectedFile, setSelectedFile] = useState<FileNode | null>(null);

  const filesQuery = useFilesQuery(currentPath, activeTab, apiFetch);
  const storageStatsQuery = useStorageStatsQuery(apiFetch);

  // Update store when data arrives
  useEffect(() => {
    if (Array.isArray(filesQuery.data)) {
      setFiles(filesQuery.data);
    } else {
      setFiles([]);
    }
  }, [filesQuery.data, setFiles]);

  const storageStats = useMemo(() => {
    const data = storageStatsQuery.data || {};
    return {
      total: Number(data.total ?? data.totalBytes ?? 0),
      used: Number(data.used ?? data.usedBytes ?? 0),
      free: Number(data.free ?? data.freeBytes ?? 0),
    };
  }, [storageStatsQuery.data]);

  const filesError = useMemo(() => {
    if (filesQuery.isError) {
       return filesQuery.error instanceof Error ? filesQuery.error.message : "Failed to load directory";
    }
    return "";
  }, [filesQuery.isError, filesQuery.error]);

  const driveHealthStatus = useMemo(() => {
    if (storageStatsQuery.isLoading) return "loading";
    if (storageStatsQuery.isError) return "error";
    if (storageStatsQuery.isSuccess) return "ready";
    return "idle";
  }, [storageStatsQuery.isLoading, storageStatsQuery.isError, storageStatsQuery.isSuccess]);

  const driveHealthError = useMemo(() => {
    if (storageStatsQuery.isError) {
      return storageStatsQuery.error instanceof Error ? storageStatsQuery.error.message : "Unable to load storage stats";
    }
    return "";
  }, [storageStatsQuery.isError, storageStatsQuery.error]);

  const isRefreshing = filesQuery.isFetching;

  useEffect(() => {
    if (filesQuery.isError) {
      const err = filesQuery.error as any;
      if (err?.message?.includes("agent_offline")) {
        toast.error("Android Node is offline. Open the Easy Storage app on your phone.", { duration: 6000 });
      } else if (err?.message?.includes("Unauthorized")) {
        toast.error("Unauthorized: please sign in with a valid username and node passkey.");
      } else {
        toast.error(filesQuery.error instanceof Error ? filesQuery.error.message : "Failed to load directory");
      }
    }
  }, [filesQuery.isError, filesQuery.error]);

  const { refetch: refetchFilesQuery } = filesQuery;
  const { refetch: refetchStorageStats } = storageStatsQuery;
  const loadFiles = useCallback(() => { refetchFilesQuery(); }, [refetchFilesQuery]);
  const refreshFiles = useCallback(() => { refetchFilesQuery(); }, [refetchFilesQuery]);
  const loadStorageStats = useCallback(() => { refetchStorageStats(); }, [refetchStorageStats]);

  return {
    isRefreshing,
    storageStats,
    driveHealthStatus,
    driveHealthError,
    filesError,
    apiFetch,
    loadFiles,
    refreshFiles,
    loadStorageStats,
    selectedFile,
    setSelectedFile,
  };
}
