import { useCallback, useState } from 'react';
import { getFileType, formatFileSize } from '../utils/formatters';

interface PreviewOptions {
  onOpen?: (file: any) => void;
  onClose?: () => void;
}

export const usePreview = ({
  onOpen,
  onClose
}: PreviewOptions = {}) => {
  const [previewFile, setPreviewFile] = useState<any | null>(null);
  const [isLoading, setIsLoading] = useState(false);

  const openPreview = useCallback(async (file: any) => {
    setIsLoading(true);
    try {
      // In a real app, this would fetch the actual preview data
      // For now, we'll simulate with the file data we have
      const previewData = {
        ...file,
        type: getFileType(file.name, file.type),
        sizeFormatted: formatFileSize(file.size)
      };

      setPreviewFile(previewData);
      if (onOpen) {
        await onOpen(file);
      }
    } finally {
      setIsLoading(false);
    }
  }, [onOpen]);

  const closePreview = useCallback(() => {
    setPreviewFile(null);
    if (onClose) {
      onClose();
    }
  }, [onClose]);

  const togglePreview = useCallback((file: any) => {
    if (previewFile) {
      closePreview();
    } else {
      openPreview(file);
    }
  }, [previewFile, openPreview, closePreview]);

  return {
    previewFile,
    isLoading,
    openPreview,
    closePreview,
    togglePreview
  };
};