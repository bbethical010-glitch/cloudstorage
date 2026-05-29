import { useState, useCallback, useMemo, useEffect } from "react";
import { FileNode } from "../../components/web/console/types";
import type { P2PResponse } from "../p2pTransport";
import { toast } from "sonner";
import { useFilesQuery, useStorageStatsQuery } from "../api/useFiles";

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
  const [currentPath, setCurrentPath] = useState<string>("");
  const [sortField, setSortField] = useState<"name" | "size" | "lastModified" | "type">("name");
  const [sortDirection, setSortDirection] = useState<"asc" | "desc">("asc");
  const [searchQuery, setSearchQuery] = useState("");
  const [selectedFile, setSelectedFile] = useState<FileNode | null>(null);
  const [selectedFiles, setSelectedFiles] = useState<Set<string>>(new Set());
  const [lastSelectedIndex, setLastSelectedIndex] = useState<number | null>(null);

  const filesQuery = useFilesQuery(currentPath, activeTab, apiFetch);
  const storageStatsQuery = useStorageStatsQuery(apiFetch);

  const files: FileNode[] = useMemo(() => {
    return Array.isArray(filesQuery.data) ? filesQuery.data : [];
  }, [filesQuery.data]);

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

  const setFiles = (files: any) => {};
  const setFilesError = (error: any) => {};
  const { refetch: refetchFilesQuery } = filesQuery;
  const { refetch: refetchStorageStats } = storageStatsQuery;
  const loadFiles = useCallback(() => { refetchFilesQuery(); }, [refetchFilesQuery]);
  const refreshFiles = useCallback(() => { refetchFilesQuery(); }, [refetchFilesQuery]);
  const loadStorageStats = useCallback(() => { refetchStorageStats(); }, [refetchStorageStats]);

  const clearSelection = useCallback(() => {
    setSelectedFiles(new Set());
    setLastSelectedIndex(null);
  }, []);

  const navigateTo = useCallback((itemPath: string) => {
    setCurrentPath(itemPath);
  }, []);

  const navigateUp = useCallback(() => {
    if (!currentPath) return;
    const segments = currentPath.split("/");
    segments.pop();
    setCurrentPath(segments.join("/"));
  }, [currentPath]);

  const toggleSort = useCallback((field: "name" | "size" | "lastModified" | "type") => {
    if (sortField === field) setSortDirection((prev) => (prev === "asc" ? "desc" : "asc"));
    else {
      setSortField(field);
      setSortDirection("asc");
    }
  }, [sortField]);

  const filteredAndSortedFiles = useMemo(
    () =>
      files
        .filter((f) => f.name.toLowerCase().includes(searchQuery.toLowerCase()))
        .sort((a, b) => {
          if (a.isDirectory && !b.isDirectory) return -1;
          if (!a.isDirectory && b.isDirectory) return 1;

          let val = 0;
          switch (sortField) {
            case "name":
              val = a.name.localeCompare(b.name);
              break;
            case "size":
              val = (a.size || 0) - (b.size || 0);
              break;
            case "lastModified":
              val = (a.lastModified || 0) - (b.lastModified || 0);
              break;
            case "type":
              const getExt = (n: string) => n.split(".").pop()?.toLowerCase() || "";
              val = getExt(a.name).localeCompare(getExt(b.name));
              break;
          }
          return sortDirection === "asc" ? val : -val;
        }),
    [files, searchQuery, sortDirection, sortField]
  );

  const selectAll = useCallback(() => {
    const allIds = new Set(filteredAndSortedFiles.map(f => f.id));
    setSelectedFiles(allIds);
  }, [filteredAndSortedFiles]);

  const toggleSelection = useCallback(
    (e: React.MouseEvent | KeyboardEvent, fileId: string, index: number) => {
      if (e && 'stopPropagation' in e) e.stopPropagation();
      let newSelection = new Set(selectedFiles);
      
      if (e.shiftKey && lastSelectedIndex !== null) {
        const start = Math.min(index, lastSelectedIndex);
        const end = Math.max(index, lastSelectedIndex);
        if (!e.metaKey && !e.ctrlKey) {
          newSelection.clear();
        }
        for (let i = start; i <= end; i++) newSelection.add(filteredAndSortedFiles[i].id);
      } else if (e.metaKey || e.ctrlKey) {
        if (newSelection.has(fileId)) newSelection.delete(fileId);
        else newSelection.add(fileId);
        setLastSelectedIndex(index);
      } else {
        newSelection.clear();
        newSelection.add(fileId);
        setLastSelectedIndex(index);
      }
      setSelectedFiles(newSelection);
    },
    [selectedFiles, lastSelectedIndex, filteredAndSortedFiles]
  );

  return {
    files,
    setFiles,
    currentPath,
    setCurrentPath,
    isRefreshing,
    storageStats,
    driveHealthStatus,
    driveHealthError,
    sortField,
    setSortField,
    sortDirection,
    setSortDirection,
    searchQuery,
    setSearchQuery,
    selectedFile,
    setSelectedFile,
    selectedFiles,
    setSelectedFiles,
    lastSelectedIndex,
    setLastSelectedIndex,
    filesError,
    setFilesError,
    apiFetch,
    loadFiles,
    refreshFiles,
    loadStorageStats,
    navigateTo,
    navigateUp,
    toggleSort,
    filteredAndSortedFiles,
    clearSelection,
    selectAll,
    toggleSelection,
  };
}
