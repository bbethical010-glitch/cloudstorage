import { create } from 'zustand';
import { devtools } from 'zustand/middleware';

export interface FileNode {
  id: string; // Used as the full uri
  name: string;
  path: string;
  isDirectory: boolean;
  size: number;
  lastModified: number;
  mimeType?: string;
}

export type SortField = 'name' | 'size' | 'lastModified' | 'type';
export type SortDirection = 'asc' | 'desc';

interface FileState {
  files: FileNode[];
  currentPath: string;
  searchQuery: string;
  sortField: SortField;
  sortDirection: SortDirection;
  selectedFiles: Set<string>;
  lastSelectedIndex: number | null;
  selectedFile: FileNode | null;
  
  setFiles: (files: FileNode[]) => void;
  setCurrentPath: (path: string) => void;
  setSearchQuery: (query: string) => void;
  setSort: (field: SortField, direction: SortDirection) => void;
  setSelectedFile: (file: FileNode | null) => void;
  
  toggleSelection: (id: string, index: number, isShiftKey: boolean) => void;
  selectAll: (ids: string[]) => void;
  clearSelection: () => void;
}

export const useFileStore = create<FileState>()(
  devtools(
    (set, get) => ({
      files: [],
      currentPath: '/',
      searchQuery: '',
      sortField: 'name',
      sortDirection: 'asc',
      selectedFiles: new Set<string>(),
      lastSelectedIndex: null,
      selectedFile: null,

      setFiles: (files) => set({ files }, false, 'FileStore/setFiles'),
      
      setCurrentPath: (path) => {
        // Security Check: Basic path traversal prevention client-side
        // While the server must enforce this, we prevent obvious exploits in state
        if (path.includes('../') || path.includes('..\\')) {
           console.warn('Path traversal attempt detected and blocked in state.');
           return;
        }
        set({ currentPath: path, selectedFiles: new Set(), lastSelectedIndex: null }, false, 'FileStore/setCurrentPath');
      },
      
      setSearchQuery: (query) => set({ searchQuery: query }, false, 'FileStore/setSearchQuery'),
      
      setSort: (field, direction) => set({ sortField: field, sortDirection: direction }, false, 'FileStore/setSort'),

      setSelectedFile: (file) => set({ selectedFile: file }, false, 'FileStore/setSelectedFile'),

      toggleSelection: (id, index, isShiftKey) => set((state) => {
        const newSelected = new Set(state.selectedFiles);
        if (isShiftKey && state.lastSelectedIndex !== null) {
          const start = Math.min(state.lastSelectedIndex, index);
          const end = Math.max(state.lastSelectedIndex, index);
          const filesArray = state.files; // Assuming files are already sorted in the view
          for (let i = start; i <= end; i++) {
            if (filesArray[i]) newSelected.add(filesArray[i].id);
          }
        } else {
          if (newSelected.has(id)) {
            newSelected.delete(id);
          } else {
            newSelected.add(id);
          }
        }
        return { selectedFiles: newSelected, lastSelectedIndex: index };
      }, false, 'FileStore/toggleSelection'),

      selectAll: (ids) => set({ selectedFiles: new Set(ids) }, false, 'FileStore/selectAll'),
      
      clearSelection: () => set({ selectedFiles: new Set(), lastSelectedIndex: null }, false, 'FileStore/clearSelection'),
    }),
    { name: 'FileStore' }
  )
);
