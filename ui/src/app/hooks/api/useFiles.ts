import { useQuery, useMutation, useQueryClient } from "@tanstack/react-query";
import { StorageAdapter } from "../../lib/StorageAdapter";

export function useFilesQuery(path: string, activeTab?: string, apiFetch?: any) {
  return useQuery({
    queryKey: ['files', path, activeTab],
    queryFn: () => StorageAdapter.listFiles(path, activeTab, apiFetch),
  });
}

export function useStorageStatsQuery(apiFetch?: any) {
  return useQuery({
    queryKey: ['storageStats'],
    queryFn: () => StorageAdapter.getStorageStats(apiFetch),
  });
}

export function useFileMutations(apiFetch?: any) {
  const queryClient = useQueryClient();

  const deleteMutation = useMutation({
    mutationFn: (params: { id?: string; path?: string }) => StorageAdapter.deleteItem(params, apiFetch),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['files'] });
      queryClient.invalidateQueries({ queryKey: ['storageStats'] });
    }
  });

  const renameMutation = useMutation({
    mutationFn: (params: { id?: string; path?: string, newName: string }) => StorageAdapter.renameItem(params, apiFetch),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['files'] });
    }
  });

  const createFolderMutation = useMutation({
    mutationFn: (params: { name: string, path: string }) => StorageAdapter.createFolder(params, apiFetch),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['files'] });
    }
  });

  const moveItemsMutation = useMutation({
    mutationFn: (params: { paths: string[], destination: string }) => StorageAdapter.moveItems(params, apiFetch),
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['files'] });
    }
  });

  return {
    deleteMutation,
    renameMutation,
    createFolderMutation,
    moveItemsMutation
  };
}
