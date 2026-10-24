export interface FileNode {
  id: string;
  name: string;
  path: string;
  isDirectory: boolean;
  size: number;
  lastModified?: number;
  modifiedAt?: number;
  mimeType?: string;
  originalName?: string;
  /** Optional host-provided content proof for transfer validation. */
  sha256?: string;
}

export type SortField = 'name' | 'size' | 'lastModified' | 'type';
export type SortDirection = 'asc' | 'desc';

export interface ConnectedPeer {
  browserId: string;
  connectedAt: number;
  displayName: string;
  role: string;
}

export interface ActivityEvent {
  id: string;
  timestamp: number;
  action: string;
  actor: string;
  detail?: string;
}
