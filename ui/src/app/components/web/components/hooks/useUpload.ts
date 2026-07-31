import { useCallback, useRef, useState } from 'react';
import { useToast } from '@/components/ui/use-toast';

interface UploadProgress {
  percentage: number;
  uploaded: number;
  total: number;
  speed: string; // e.g., "2.5 MB/s"
  eta: string;   // e.g., "00:02:30"
}

interface UploadOptions {
  onProgress?: (fileId: string, progress: UploadProgress) => void;
  onSuccess?: (fileId: string, serverFileId: string) => void;
  onError?: (fileId: string, error: string) => void;
  onAllComplete?: () => void;
}

export const useUpload = ({
  onProgress,
  onSuccess,
  onError,
  onAllComplete
}: UploadOptions = {}) => {
  const [uploads, setUploads] = useState<Record<string, UploadProgress>>({});
  const [isUploading, setIsUploading] = useState(false);
  const uploadControllers = useRef<Map<string, AbortController>>(new Map());
  const startTimes = useRef<Map<string, number>>(new Map());
  const { toast } = useToast();

  const formatSpeed = (bytesPerSecond: number): string => {
    if (bytesPerSecond === 0) return '0 B/s';
    const k = 1024;
    const sizes = ['B/s', 'KB/s', 'MB/s', 'GB/s'];
    const i = Math.floor(Math.log(bytesPerSecond) / Math.log(k));
    return parseFloat((bytesPerSecond / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  };

  const formatTime = (seconds: number): string => {
    const hrs = Math.floor(seconds / 3600);
    const mins = Math.floor((seconds % 3600) / 60);
    const secs = Math.floor(seconds % 60);
    return [
      hrs.toString().padStart(2, '0'),
      mins.toString().padStart(2, '0'),
      secs.toString().padStart(2, '0')
    ].join(':');
  };

  const startUpload = useCallback(async (
    files: FileList,
    uploadFn: (file: File, onProgress: (progress: number) => void) => Promise<string>
  ) => {
    if (!files || files.length === 0) return;

    setIsUploading(true);
    const filesArray = Array.from(files);

    try {
      // Initialize uploads
      filesArray.forEach((file, index) => {
        const fileId = `${file.name}-${Date.now()}-${index}`;
        uploadControllers.current.set(fileId, new AbortController());
        startTimes.current.set(fileId, Date.now());
        setUploads(prev => ({
          ...prev,
          [fileId]: {
            percentage: 0,
            uploaded: 0,
            total: file.size,
            speed: '0 B/s',
            eta: '00:00:00'
          }
        }));
      });

      // Process each file
      for (let i = 0; i < filesArray.length; i++) {
        const file = filesArray[i];
        const fileId = `${file.name}-${Date.now()}-${i}`;

        const updateProgress = (percentage: number) => {
          const upload = uploads[fileId];
          if (!upload) return;

          const uploaded = Math.floor((percentage / 100) * file.size);
          const elapsed = (Date.now() - startTimes.current.get(fileId)!) / 1000;
          const speed = elapsed > 0 ? uploaded / elapsed : 0;
          const remaining = (file.size - uploaded) / Math.max(speed, 0.001);

          const progressUpdate: UploadProgress = {
            percentage,
            uploaded,
            total: file.size,
            speed: formatSpeed(speed),
            eta: formatTime(remaining)
          };

          setUploads(prev => ({
            ...prev,
            [fileId]: progressUpdate
          }));

          if (onProgress) {
            onProgress(fileId, progressUpdate);
          }
        };

        try {
          const serverFileId = await uploadFn(file, updateProgress);

          // Mark as complete
          setUploads(prev => ({
            ...prev,
            [fileId]: {
              ...prev[fileId]!,
              percentage: 100
            }
          }));

          if (onSuccess) {
            onSuccess(fileId, serverFileId);
          }
        } catch (error: any) {
          if (error.name !== 'AbortError') {
            const errorMsg = error.message || 'Upload failed';

            if (onError) {
              onError(fileId, errorMsg);
            } else {
              toast({
                title: 'Upload failed',
                description: errorMsg,
                variant: 'destructive'
              });
            }
          }
        } finally {
          // Cleanup
          uploadControllers.current.delete(fileId);
          startTimes.current.delete(fileId);
        }
      }

      // Check if all uploads are done
      const remaining = Object.keys(uploads).length;
      if (remaining === 0 && onAllComplete) {
        onAllComplete();
      }
    } finally {
      setIsUploading(false);
    }
  }, [onProgress, onSuccess, onError, onAllComplete, toast]);

  const cancelUpload = useCallback((fileId: string) => {
    const controller = uploadControllers.current.get(fileId);
    if (controller) {
      controller.abort();
      uploadControllers.current.delete(fileId);
      startTimes.current.delete(fileId);

      setUploads(prev => {
        const newState = { ...prev };
        delete newState[fileId];
        return newState;
      });
    }
  }, []);

  const cancelAllUploads = useCallback(() => {
    uploadControllers.current.forEach(controller => controller.abort());
    uploadControllers.current.clear();
    startTimes.current.clear();
    setUploads({});
  }, []);

  const getUploadProgress = useCallback((fileId: string) => {
    return uploads[fileId] || null;
  }, [uploads]);

  return {
    uploads,
    isUploading,
    startUpload,
    cancelUpload,
    cancelAllUploads,
    getUploadProgress
  };
};