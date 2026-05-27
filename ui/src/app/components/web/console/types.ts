export interface FileNode {
  id: string; // Used as the full uri
  name: string;
  path: string; // Added path property
  isDirectory: boolean;
  size: number;
  lastModified: number;
  mimeType?: string;
}
