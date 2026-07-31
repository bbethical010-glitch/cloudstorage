// File type constants
export const FILE_TYPES = {
  IMAGE: 'image',
  VIDEO: 'video',
  PDF: 'pdf',
  TEXT: 'text',
  ARCHIVE: 'archive',
  CODE: 'code',
  DOCUMENT: 'document',
  AUDIO: 'audio'
} as const;

// File extensions by type
export const FILE_EXTENSIONS = {
  [FILE_TYPES.IMAGE]: ['jpg', 'jpeg', 'png', 'gif', 'bmp', 'webp', 'svg', 'tiff'],
  [FILE_TYPES.VIDEO]: ['mp4', 'webm', 'ogg', 'mov', 'avi', 'mkv'],
  [FILE_TYPES.PDF]: ['pdf'],
  [FILE_TYPES.TEXT]: ['txt', 'md', 'log', 'ini', 'cfg', 'conf'],
  [FILE_TYPES.CODE]: ['js', 'ts', 'jsx', 'tsx', 'html', 'css', 'scss', 'json', 'xml', 'yaml', 'yml', 'py', 'java', 'c', 'cpp', 'cs', 'go', 'rs', 'php', 'rb'],
  [FILE_TYPES.DOCUMENT]: ['doc', 'docx', 'xls', 'xlsx', 'ppt', 'pptx', 'odt', 'ods', 'odp'],
  [FILE_TYPES.ARCHIVE]: ['zip', 'rar', '7z', 'tar', 'gz', 'bz2'],
  [FILE_TYPES.AUDIO]: ['mp3', 'wav', 'ogg', 'flac', 'aac', 'm4a']
} as const;

// Size thresholds for display
export const SIZE_THRESHOLDS = {
  BYTE: 1024,
  KB: 1024 * 1024,
  MB: 1024 * 1024 * 1024,
  GB: 1024 * 1024 * 1024 * 1024
} as const;

// Default page size for pagination
export const DEFAULT_PAGE_SIZE = 50;

// Supported actions
export const FILE_ACTIONS = {
  DOWNLOAD: 'download',
  RENAME: 'rename',
  MOVE: 'move',
  DELETE: 'delete',
  SHARE: 'share',
  DUPLICATE: 'duplicate'
} as const;