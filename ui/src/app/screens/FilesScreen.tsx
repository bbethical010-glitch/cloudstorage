import React, { useState, useRef } from 'react';
import {
  Folder,
  FileText,
  Image as ImageIcon,
  Video,
  Music,
  Download,
  Trash2,
  Edit2,
  Plus,
  Upload,
  ChevronRight,
  FolderPlus,
  LayoutGrid,
  List as ListIcon,
  Share2,
} from 'lucide-react';
import { Button } from '../components/common/Button';
import { Card } from '../components/common/Card';
import { SearchBar, TextInput } from '../components/common/Input';
import { EmptyState } from '../components/common/EmptyState';
import { Modal } from '../components/common/Modal';
import { SkeletonRow } from '../components/common/Skeleton';
import type { FileNode } from '../components/web/console/types';

interface FilesScreenProps {
  files: FileNode[];
  currentPath: string;
  onNavigatePath: (path: string) => void;
  onUploadFiles: (files: FileList | File[]) => void;
  onCreateFolder: (name: string) => Promise<void>;
  onRenameItem: (item: FileNode, newName: string) => Promise<void>;
  onDeleteItem: (item: FileNode) => Promise<void>;
  onDownloadItem: (item: FileNode) => void;
  onShareItem?: (item: FileNode) => void;
  isLoading?: boolean;
}

export const FilesScreen: React.FC<FilesScreenProps> = ({
  files,
  currentPath,
  onNavigatePath,
  onUploadFiles,
  onCreateFolder,
  onRenameItem,
  onDeleteItem,
  onDownloadItem,
  onShareItem,
  isLoading = false,
}) => {
  const [searchQuery, setSearchQuery] = useState('');
  const [viewMode, setViewMode] = useState<'list' | 'grid'>('list');
  const [isDragOver, setIsDragOver] = useState(false);

  // Modals state
  const [isCreateFolderOpen, setIsCreateFolderOpen] = useState(false);
  const [newFolderName, setNewFolderName] = useState('');
  const [itemToRename, setItemToRename] = useState<FileNode | null>(null);
  const [renameValue, setRenameValue] = useState('');
  const [itemToDelete, setItemToDelete] = useState<FileNode | null>(null);

  const fileInputRef = useRef<HTMLInputElement>(null);

  const formatSize = (bytes: number): string => {
    if (bytes <= 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return `${(bytes / Math.pow(k, i)).toFixed(1)} ${sizes[i]}`;
  };

  const formatDate = (timestamp?: number): string => {
    if (!timestamp) return 'Recent';
    const date = new Date(timestamp);
    return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' });
  };

  const getFileIcon = (file: FileNode) => {
    if (file.isDirectory) {
      return <Folder size={20} color="var(--esc-midnight, #254B73)" />;
    }
    const ext = file.name.split('.').pop()?.toLowerCase();
    if (['jpg', 'jpeg', 'png', 'gif', 'webp', 'svg'].includes(ext || '')) {
      return <ImageIcon size={20} color="#2EC4B6" />;
    }
    if (['mp4', 'mov', 'avi', 'mkv', 'webm'].includes(ext || '')) {
      return <Video size={20} color="#FF6B57" />;
    }
    if (['mp3', 'wav', 'ogg', 'm4a', 'flac'].includes(ext || '')) {
      return <Music size={20} color="#F2A541" />;
    }
    return <FileText size={20} color="var(--esc-midnight, #254B73)" />;
  };

  // Breadcrumbs
  const pathParts = currentPath.split('/').filter(Boolean);

  const handleDragOver = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragOver(true);
  };

  const handleDragLeave = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragOver(false);
  };

  const handleDrop = (e: React.DragEvent) => {
    e.preventDefault();
    setIsDragOver(false);
    if (e.dataTransfer.files && e.dataTransfer.files.length > 0) {
      onUploadFiles(e.dataTransfer.files);
    }
  };

  const handleFileInputChange = (e: React.ChangeEvent<HTMLInputElement>) => {
    if (e.target.files && e.target.files.length > 0) {
      onUploadFiles(e.target.files);
    }
  };

  const filteredFiles = files.filter((f) =>
    f.name.toLowerCase().includes(searchQuery.toLowerCase())
  );

  return (
    <div
      style={{ display: 'flex', flexDirection: 'column', gap: '20px', maxWidth: '1200px', margin: '0 auto', width: '100%' }}
      onDragOver={handleDragOver}
      onDragLeave={handleDragLeave}
      onDrop={handleDrop}
    >
      {/* Hidden file input for upload button */}
      <input
        type="file"
        ref={fileInputRef}
        onChange={handleFileInputChange}
        style={{ display: 'none' }}
        multiple
      />

      {/* Top Bar: Breadcrumbs & Actions */}
      <div
        style={{
          display: 'flex',
          flexWrap: 'wrap',
          alignItems: 'center',
          justifyContent: 'space-between',
          gap: '16px',
        }}
      >
        {/* Breadcrumb Path */}
        <div style={{ display: 'flex', alignItems: 'center', gap: '6px', fontSize: '15px', fontWeight: 600 }}>
          <button
            type="button"
            onClick={() => onNavigatePath('/')}
            className="pressable"
            style={{
              background: 'none',
              border: 'none',
              cursor: 'pointer',
              color: pathParts.length === 0 ? 'var(--esc-ink, #202A35)' : 'var(--esc-midnight, #254B73)',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
              fontWeight: 700,
              padding: '4px 6px',
              borderRadius: '6px',
            }}
          >
            Your Folder
          </button>
          {pathParts.map((part, index) => {
            const pathUpTo = '/' + pathParts.slice(0, index + 1).join('/');
            const isLast = index === pathParts.length - 1;
            return (
              <React.Fragment key={pathUpTo}>
                <ChevronRight size={16} color="var(--esc-ink-muted, #6B7280)" />
                <button
                  type="button"
                  onClick={() => onNavigatePath(pathUpTo)}
                  className="pressable"
                  style={{
                    background: 'none',
                    border: 'none',
                    cursor: isLast ? 'default' : 'pointer',
                    color: isLast ? 'var(--esc-ink, #202A35)' : 'var(--esc-midnight, #254B73)',
                    fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
                    fontWeight: isLast ? 700 : 500,
                    padding: '4px 6px',
                    borderRadius: '6px',
                  }}
                >
                  {part}
                </button>
              </React.Fragment>
            );
          })}
        </div>

        {/* Toolbar: Search, View Mode, New Folder, Upload */}
        <div style={{ display: 'flex', alignItems: 'center', gap: '10px' }}>
          <SearchBar
            value={searchQuery}
            onChange={(e) => setSearchQuery(e.target.value)}
            onClear={() => setSearchQuery('')}
            placeholder="Search in folder…"
            style={{ maxWidth: '240px' }}
          />

          <div
            style={{
              display: 'flex',
              backgroundColor: 'var(--esc-surface, #FFFFFF)',
              border: '1.5px solid var(--esc-border, #E5E1D8)',
              borderRadius: 'var(--radius-sm, 8px)',
              overflow: 'hidden',
            }}
          >
            <button
              type="button"
              onClick={() => setViewMode('list')}
              style={{
                background: viewMode === 'list' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
                border: 'none',
                padding: '8px 10px',
                cursor: 'pointer',
                color: 'var(--esc-midnight, #254B73)',
                display: 'flex',
                alignItems: 'center',
              }}
              title="List view"
            >
              <ListIcon size={18} />
            </button>
            <button
              type="button"
              onClick={() => setViewMode('grid')}
              style={{
                background: viewMode === 'grid' ? 'var(--esc-ice-blue, #D9EAF7)' : 'transparent',
                border: 'none',
                padding: '8px 10px',
                cursor: 'pointer',
                color: 'var(--esc-midnight, #254B73)',
                display: 'flex',
                alignItems: 'center',
              }}
              title="Grid view"
            >
              <LayoutGrid size={18} />
            </button>
          </div>

          <Button
            variant="outline"
            size="md"
            icon={<FolderPlus size={18} />}
            onClick={() => {
              setNewFolderName('');
              setIsCreateFolderOpen(true);
            }}
          >
            New Folder
          </Button>

          <Button
            variant="primary"
            size="md"
            icon={<Upload size={18} />}
            onClick={() => fileInputRef.current?.click()}
          >
            Upload
          </Button>
        </div>
      </div>

      {/* Drag & Drop Visual Indicator if dragging over */}
      {isDragOver && (
        <div
          style={{
            border: '2px dashed var(--esc-midnight, #254B73)',
            borderRadius: 'var(--radius-md, 16px)',
            backgroundColor: 'rgba(217, 234, 247, 0.4)',
            padding: '40px',
            textAlign: 'center',
            color: 'var(--esc-midnight, #254B73)',
            fontWeight: 600,
            fontSize: '16px',
            fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
          }}
        >
          Drop files to upload directly to your phone
        </div>
      )}

      {/* Content Area */}
      {isLoading ? (
        <Card padding="none" radius="lg">
          <SkeletonRow />
          <SkeletonRow />
          <SkeletonRow />
          <SkeletonRow />
        </Card>
      ) : filteredFiles.length === 0 ? (
        <Card padding="lg" radius="lg">
          <EmptyState
            icon={<Folder size={48} />}
            title={searchQuery ? 'No matching files found' : 'This folder is empty'}
            description={
              searchQuery
                ? `No files match "${searchQuery}". Try a different name.`
                : 'Add photos, documents or videos from your computer to store them on your phone.'
            }
            actionLabel={searchQuery ? undefined : 'Upload Files'}
            onAction={() => fileInputRef.current?.click()}
          />
        </Card>
      ) : viewMode === 'list' ? (
        /* List View */
        <Card padding="none" radius="lg" style={{ overflow: 'hidden' }}>
          <div
            style={{
              display: 'grid',
              gridTemplateColumns: '1fr 140px 160px 140px',
              padding: '12px 20px',
              backgroundColor: 'var(--esc-canvas, #F5F4EF)',
              borderBottom: '1.5px solid var(--esc-border, #E5E1D8)',
              fontSize: '13px',
              fontWeight: 700,
              color: 'var(--esc-ink-muted, #6B7280)',
              fontFamily: "var(--font-display, 'Space Grotesk', sans-serif)",
            }}
          >
            <span>Name</span>
            <span>Size</span>
            <span>Modified</span>
            <span style={{ textAlign: 'right' }}>Actions</span>
          </div>

          <div>
            {filteredFiles.map((file, idx) => (
              <div
                key={file.id || file.path || idx}
                style={{
                  display: 'grid',
                  gridTemplateColumns: '1fr 140px 160px 140px',
                  padding: '14px 20px',
                  alignItems: 'center',
                  borderBottom: '1px solid var(--esc-divider, #F0EDE6)',
                  backgroundColor: 'var(--esc-surface, #FFFFFF)',
                  transition: 'background-color 0.1s ease',
                }}
              >
                {/* File Name & Icon */}
                <div
                  style={{
                    display: 'flex',
                    alignItems: 'center',
                    gap: '12px',
                    cursor: file.isDirectory ? 'pointer' : 'default',
                    overflow: 'hidden',
                  }}
                  onClick={() => {
                    if (file.isDirectory) {
                      const nextPath = currentPath === '/' ? `/${file.name}` : `${currentPath}/${file.name}`;
                      onNavigatePath(nextPath);
                    }
                  }}
                >
                  <div
                    style={{
                      width: '36px',
                      height: '36px',
                      borderRadius: '8px',
                      backgroundColor: file.isDirectory ? 'var(--esc-ice-blue, #D9EAF7)' : 'rgba(37, 75, 115, 0.06)',
                      display: 'flex',
                      alignItems: 'center',
                      justifyContent: 'center',
                      flexShrink: 0,
                    }}
                  >
                    {getFileIcon(file)}
                  </div>
                  <span
                    style={{
                      fontSize: '15px',
                      fontWeight: 600,
                      color: 'var(--esc-ink, #202A35)',
                      textOverflow: 'ellipsis',
                      overflow: 'hidden',
                      whiteSpace: 'nowrap',
                    }}
                  >
                    {file.name}
                  </span>
                </div>

                {/* Size */}
                <span style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                  {file.isDirectory ? '—' : formatSize(file.size)}
                </span>

                {/* Date */}
                <span style={{ fontSize: '14px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                  {formatDate(file.lastModified || file.modifiedAt)}
                </span>

                {/* Actions */}
                <div style={{ display: 'flex', alignItems: 'center', justifyContent: 'flex-end', gap: '4px' }}>
                  {!file.isDirectory && (
                    <button
                      type="button"
                      onClick={() => onDownloadItem(file)}
                      className="pressable"
                      style={{
                        background: 'none',
                        border: 'none',
                        padding: '6px',
                        cursor: 'pointer',
                        color: 'var(--esc-midnight, #254B73)',
                        borderRadius: '6px',
                      }}
                      title="Download"
                      aria-label={`Download ${file.name}`}
                    >
                      <Download size={18} />
                    </button>
                  )}
                  {onShareItem && (
                    <button
                      type="button"
                      onClick={() => onShareItem(file)}
                      className="pressable"
                      style={{
                        background: 'none',
                        border: 'none',
                        padding: '6px',
                        cursor: 'pointer',
                        color: 'var(--esc-midnight, #254B73)',
                        borderRadius: '6px',
                      }}
                      title="Share link"
                      aria-label={`Share ${file.name}`}
                    >
                      <Share2 size={18} />
                    </button>
                  )}
                  <button
                    type="button"
                    onClick={() => {
                      setItemToRename(file);
                      setRenameValue(file.name);
                    }}
                    className="pressable"
                    style={{
                      background: 'none',
                      border: 'none',
                      padding: '6px',
                      cursor: 'pointer',
                      color: 'var(--esc-ink-muted, #6B7280)',
                      borderRadius: '6px',
                    }}
                    title="Rename"
                    aria-label={`Rename ${file.name}`}
                  >
                    <Edit2 size={18} />
                  </button>
                  <button
                    type="button"
                    onClick={() => setItemToDelete(file)}
                    className="pressable"
                    style={{
                      background: 'none',
                      border: 'none',
                      padding: '6px',
                      cursor: 'pointer',
                      color: 'var(--esc-alert-red, #E63946)',
                      borderRadius: '6px',
                    }}
                    title="Delete"
                    aria-label={`Delete ${file.name}`}
                  >
                    <Trash2 size={18} />
                  </button>
                </div>
              </div>
            ))}
          </div>
        </Card>
      ) : (
        /* Grid View */
        <div style={{ display: 'grid', gridTemplateColumns: 'repeat(auto-fill, minmax(180px, 1fr))', gap: '16px' }}>
          {filteredFiles.map((file, idx) => (
            <Card
              key={file.id || file.path || idx}
              variant="interactive"
              padding="sm"
              style={{
                display: 'flex',
                flexDirection: 'column',
                gap: '8px',
                cursor: file.isDirectory ? 'pointer' : 'default',
              }}
              onClick={() => {
                if (file.isDirectory) {
                  const nextPath = currentPath === '/' ? `/${file.name}` : `${currentPath}/${file.name}`;
                  onNavigatePath(nextPath);
                }
              }}
            >
              <div
                style={{
                  height: '110px',
                  borderRadius: '10px',
                  backgroundColor: file.isDirectory ? 'var(--esc-ice-blue, #D9EAF7)' : 'rgba(37, 75, 115, 0.05)',
                  display: 'flex',
                  alignItems: 'center',
                  justifyContent: 'center',
                }}
              >
                {getFileIcon(file)}
              </div>
              <div style={{ overflow: 'hidden' }}>
                <div
                  style={{
                    fontSize: '14px',
                    fontWeight: 600,
                    color: 'var(--esc-ink, #202A35)',
                    whiteSpace: 'nowrap',
                    overflow: 'hidden',
                    textOverflow: 'ellipsis',
                  }}
                >
                  {file.name}
                </div>
                <div style={{ fontSize: '12px', color: 'var(--esc-ink-muted, #6B7280)' }}>
                  {file.isDirectory ? 'Folder' : formatSize(file.size)}
                </div>
              </div>
            </Card>
          ))}
        </div>
      )}

      {/* Modal: Create Folder */}
      <Modal
        isOpen={isCreateFolderOpen}
        onClose={() => setIsCreateFolderOpen(false)}
        title="Create New Folder"
        description="Choose a clear name for your new folder."
      >
        <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
          <TextInput
            label="Folder Name"
            value={newFolderName}
            onChange={(e) => setNewFolderName(e.target.value)}
            placeholder="e.g. Summer Photos"
            autoFocus
          />
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
            <Button variant="ghost" onClick={() => setIsCreateFolderOpen(false)}>
              Cancel
            </Button>
            <Button
              variant="primary"
              disabled={!newFolderName.trim()}
              onClick={async () => {
                await onCreateFolder(newFolderName.trim());
                setIsCreateFolderOpen(false);
              }}
            >
              Create Folder
            </Button>
          </div>
        </div>
      </Modal>

      {/* Modal: Rename Item */}
      <Modal
        isOpen={itemToRename !== null}
        onClose={() => setItemToRename(null)}
        title={`Rename ${itemToRename?.isDirectory ? 'Folder' : 'File'}`}
      >
        <div style={{ display: 'flex', flexDirection: 'column', gap: '20px' }}>
          <TextInput
            label="New Name"
            value={renameValue}
            onChange={(e) => setRenameValue(e.target.value)}
            autoFocus
          />
          <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px' }}>
            <Button variant="ghost" onClick={() => setItemToRename(null)}>
              Cancel
            </Button>
            <Button
              variant="primary"
              disabled={!renameValue.trim() || renameValue === itemToRename?.name}
              onClick={async () => {
                if (itemToRename) {
                  await onRenameItem(itemToRename, renameValue.trim());
                  setItemToRename(null);
                }
              }}
            >
              Save Name
            </Button>
          </div>
        </div>
      </Modal>

      {/* Modal: Delete Confirmation */}
      <Modal
        isOpen={itemToDelete !== null}
        onClose={() => setItemToDelete(null)}
        title={`Delete ${itemToDelete?.isDirectory ? 'Folder' : 'File'}?`}
        description={`Are you sure you want to delete "${itemToDelete?.name}"? This action cannot be undone.`}
      >
        <div style={{ display: 'flex', justifyContent: 'flex-end', gap: '10px', marginTop: '12px' }}>
          <Button variant="ghost" onClick={() => setItemToDelete(null)}>
            Cancel
          </Button>
          <Button
            variant="danger"
            onClick={async () => {
              if (itemToDelete) {
                await onDeleteItem(itemToDelete);
                setItemToDelete(null);
              }
            }}
          >
            Delete Permanently
          </Button>
        </div>
      </Modal>
    </div>
  );
};
