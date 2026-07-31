import { SIZE_THRESHOLDS } from './constants';

/**
 * Format file size to human readable format
 */
export const formatFileSize = (bytes: number): string => {
  if (bytes === 0) return '0 Bytes';

  const k = 1024;
  const sizes = ['Bytes', 'KB', 'MB', 'GB', 'TB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));

  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
};

/**
 * Format timestamp to relative time or date string
 */
export const formatDate = (timestamp: number): string => {
  const date = new Date(timestamp);
  const now = new Date();
  const diffInSeconds = Math.floor((now.getTime() - date.getTime()) / 1000);

  if (diffInSeconds < 60) {
    return 'just now';
  } else if (diffInSeconds < 3600) {
    const minutes = Math.floor(diffInSeconds / 60);
    return `${minutes} minute${minutes !== 1 ? 's' : ''} ago`;
  } else if (diffInSeconds < 86400) {
    const hours = Math.floor(diffInSeconds / 3600);
    return `${hours} hour${hours !== 1 ? 's' : ''} ago`;
  } else if (diffInSeconds < 604800) { // 7 days
    const days = Math.floor(diffInSeconds / 86400);
    return `${days} day${days !== 1 ? 's' : ''} ago`;
  } else {
    return date.toLocaleDateString(undefined, {
      year: 'numeric',
      month: 'short',
      day: 'numeric'
    });
  }
};

/**
 * Format timestamp to time string
 */
export const formatTime = (timestamp: number): string => {
  return new Date(timestamp).toLocaleTimeString(undefined, {
    hour: '2-digit',
    minute: '2-digit'
  });
};

/**
 * Get file type from filename or mime type
 */
export const getFileType = (filename: string, mimeType?: string): string => {
  if (mimeType) {
    if (mimeType.startsWith('image/')) return 'image';
    if (mimeType.startsWith('video/')) return 'video';
    if (mimeType === 'application/pdf') return 'pdf';
    if (mimeType.startsWith('text/')) return 'text';
    if (mimeType.startsWith('audio/')) return 'audio';
  }

  const extension = filename.split('.').pop()?.toLowerCase() ?? '';

  // Check each type for extension match
  // This would normally import from constants, but to avoid circular deps:
  const imageExt = ['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg', 'tiff'];
  const videoExt = ['mp4', 'webm', 'ogg', 'mov', 'avi', 'mkv'];
  const pdfExt = ['pdf'];
  const textExt = ['txt', 'md', 'log', 'ini', 'cfg', 'conf'];
  const codeExt = ['js', 'ts', 'jsx', 'tsx', 'html', 'css', 'scss', 'json', 'xml', 'yaml', 'yml', 'py', 'java', 'c', 'cpp', 'cs', 'go', 'rs', 'php', 'rb'];
  const docExt = ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'ods', 'odp'];
  const archiveExt = ['zip', 'rar', '7z', 'tar', 'gz', 'bz2'];
  const audioExt = ['mp3', 'wav', 'ogg', 'flac', 'aac', 'm4a'];

  if (imageExt.includes(extension)) return 'image';
  if (videoExt.includes(extension)) return 'video';
  if (pdfExt.includes(extension)) return 'pdf';
  if (textExt.includes(extension)) return 'text';
  if (codeExt.includes(extension)) return 'code';
  if (docExt.includes(extension)) return 'document';
  if (archiveExt.includes(extension)) return 'archive';
  if (audioExt.includes(extension)) return 'audio';

  return 'other';
};

/**
 * Get file icon name based on type
 */
export const getFileIconName = (fileType: string): string => {
  const iconMap: Record<string, string> = {
    image: 'Image',
    video: 'Video',
    pdf: 'FileText',
    text: 'Text',
    code: 'Code',
    document: 'FileText',
    archive: 'Archive',
    audio: 'Music',
    other: 'File'
  };

  return iconMap[fileType] || 'File';
};

/**
 * Truncate filename to max length while preserving extension
 */
export const truncateFilename = (filename: string, maxLength: number = 20): string => {
  if (filename.length <= maxLength) return filename;

  const parts = filename.split('.');
  if (parts.length <= 1) return filename.slice(0, maxLength) + '...';

  const extension = `.${parts.pop()}`;
  const name = parts.join('.');

  if (name.length <= 3) {
    return name.substring(0, 1) + '...' + extension;
  }

  const availableLength = maxLength - extension.length - 3; // 3 for ellipsis
  if (availableLength <= 1) {
    return '...' + extension;
  }

  return name.substring(0, availableLength) + '...' + extension;
};