import React from 'react';
import { AppIcon, type IconName } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface EmptyStateV2Props {
  title?: string;
  description?: string;
  icon?: IconName;
  onUploadClick?: () => void;
  onCreateFolderClick?: () => void;
  showActions?: boolean;
}

/** An empty folder: what it means and the one or two things you can do (buttons only for allowed roles). */
export const EmptyStateV2: React.FC<EmptyStateV2Props> = ({
  title = 'No files here yet',
  description = 'Drop files anywhere on this page, or upload them. They go straight to your drive.',
  icon = 'folder-open',
  onUploadClick,
  onCreateFolderClick,
  showActions = true,
}) => {
  const { canUpload, canCreateFolder } = usePermissions();
  return (
    <div data-request-status="empty" className="w-full py-16 px-6 flex flex-col items-center justify-center text-center">
      <span className="mb-5 flex h-16 w-16 items-center justify-center rounded-gs-card border-2 border-gs-outline bg-gs-tint-mustard text-gs-text">
        <AppIcon name={icon} size={28} />
      </span>
      <h3 className="mb-1.5 text-2xl font-bold text-gs-text">{title}</h3>
      <p className="mb-6 max-w-md text-sm leading-relaxed text-gs-text-2">{description}</p>
      <div className="flex flex-wrap items-center justify-center gap-2">
        {showActions && canUpload && onUploadClick && (
          <Button variant="primary" icon="upload" onClick={onUploadClick}>Upload files</Button>
        )}
        {showActions && canCreateFolder && onCreateFolderClick && (
          <Button variant="secondary" icon="folder-plus" onClick={onCreateFolderClick}>New folder</Button>
        )}
      </div>
    </div>
  );
};
