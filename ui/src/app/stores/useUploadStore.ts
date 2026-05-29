import { create } from 'zustand';
import { devtools } from 'zustand/middleware';

type UploadStatus = 'idle' | 'uploading' | 'finalizing' | 'extracting' | 'success' | 'error' | 'partial';

interface FolderProgress {
  success: number;
  uploading: number;
  failed: number;
  total: number;
}

interface UploadState {
  uploadStatus: UploadStatus;
  uploadProgress: number;
  folderProgress: FolderProgress;
  isUploading: boolean;

  setUploadStatus: (status: UploadStatus) => void;
  setUploadProgress: (progress: number) => void;
  setFolderProgress: (progress: FolderProgress) => void;
  setIsUploading: (isUploading: boolean) => void;
  
  startUpload: () => void;
  finishUpload: (status: 'success' | 'error' | 'partial') => void;
  resetUpload: () => void;
}

const initialState = {
  uploadStatus: 'idle' as UploadStatus,
  uploadProgress: 0,
  folderProgress: { success: 0, uploading: 0, failed: 0, total: 0 },
  isUploading: false,
};

export const useUploadStore = create<UploadState>()(
  devtools(
    (set) => ({
      ...initialState,
      setUploadStatus: (status) => set({ uploadStatus: status }, false, 'Upload/setStatus'),
      setUploadProgress: (progress) => set({ uploadProgress: progress }, false, 'Upload/setProgress'),
      setFolderProgress: (progress) => set({ folderProgress: progress }, false, 'Upload/setFolderProgress'),
      setIsUploading: (isUploading) => set({ isUploading }, false, 'Upload/setIsUploading'),
      
      startUpload: () => set({ 
        isUploading: true, 
        uploadProgress: 0, 
        uploadStatus: 'uploading' 
      }, false, 'Upload/start'),
      
      finishUpload: (status) => {
        set({
          isUploading: false,
          uploadProgress: status === 'success' ? 100 : undefined,
          uploadStatus: status,
        }, false, `Upload/finish:${status}`);

        // Automatically reset after a delay
        setTimeout(() => {
          set({ uploadStatus: 'idle' }, false, 'Upload/reset');
        }, 3000);
      },

      resetUpload: () => set(initialState, false, 'Upload/resetAll'),
    }),
    { name: 'UploadStore' }
  )
);
