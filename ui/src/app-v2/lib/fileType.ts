import type { IconName } from '../components/ui/AppIcon';

/** The kinds of file Enablit tells apart. Same groups as the phone app (FileTypeColors.kt). */
export type FileKind = 'folder' | 'pdf' | 'image' | 'video' | 'audio' | 'archive' | 'document' | 'code' | 'other';

const EXTENSIONS: ReadonlyArray<[FileKind, string]> = [
  ['pdf', 'pdf'],
  ['image', 'jpg jpeg png gif webp heic heif bmp svg tif tiff avif dng raw'],
  ['video', 'mp4 mov mkv webm avi m4v 3gp wmv'],
  ['audio', 'mp3 m4a aac wav flac ogg opus amr wma'],
  ['archive', 'zip rar 7z tar gz tgz bz2 xz zst apk aab jar'],
  ['code', 'kt kts java js mjs cjs ts tsx jsx py rb go rs c h cc cpp hpp cs swift m php sh zsh bash json yaml yml toml xml html htm css scss sql gradle ini conf'],
  ['document', 'doc docx odt rtf txt md pages xls xlsx ods csv ppt pptx odp key numbers epub'],
];
const KIND_BY_EXTENSION = new Map(EXTENSIONS.flatMap(([kind, list]) => list.split(' ').map(ext => [ext, kind] as const)));

/** One flat tint and one icon per kind. Tints carry no meaning beyond "which kind"; the icon and label say it too. */
const LOOK: Record<FileKind, { tint: string; icon: IconName }> = {
  folder: { tint: 'bg-gs-tint-mustard', icon: 'folder' },
  pdf: { tint: 'bg-gs-tint-red', icon: 'file-text' },
  image: { tint: 'bg-gs-tint-blue', icon: 'image' },
  video: { tint: 'bg-gs-tint-violet', icon: 'film' },
  audio: { tint: 'bg-gs-tint-green', icon: 'audio-lines' },
  archive: { tint: 'bg-gs-tint-mustard', icon: 'file-archive' },
  document: { tint: 'bg-gs-tint-mustard', icon: 'file-text' },
  code: { tint: 'bg-gs-tint-blue', icon: 'file-code' },
  other: { tint: 'bg-gs-surface-2', icon: 'file' },
};

export function fileKind(name: string, isDirectory = false): FileKind {
  if (isDirectory) return 'folder';
  const dot = name.lastIndexOf('.');
  return (dot < 0 ? undefined : KIND_BY_EXTENSION.get(name.slice(dot + 1).toLowerCase())) ?? 'other';
}

export function fileLook(name: string, isDirectory = false): { tint: string; icon: IconName } {
  return LOOK[fileKind(name, isDirectory)];
}

/** The short label on a file card: its extension, or "File" when it has none worth showing. */
export function fileLabel(name: string): string {
  const dot = name.lastIndexOf('.');
  const ext = dot > 0 ? name.slice(dot + 1) : '';
  return ext && ext.length <= 5 ? ext.toUpperCase() : 'File';
}

/** Folders take turns through the four tints, in the order they are listed. */
const FOLDER_TINTS = ['bg-gs-tint-mustard', 'bg-gs-tint-blue', 'bg-gs-tint-red', 'bg-gs-tint-green'] as const;
export const folderTint = (index: number): string => FOLDER_TINTS[index % FOLDER_TINTS.length];
