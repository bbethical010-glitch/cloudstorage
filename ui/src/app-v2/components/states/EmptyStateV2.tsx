import React from 'react';
import { usePermissions } from '../../../../src/app/hooks/usePermissions';

interface EmptyStateV2Props {
  title?: string;
  description?: string;
  icon?: string;
  onUploadClick?: () => void;
  onCreateFolderClick?: () => void;
  showActions?: boolean;
}

export const EmptyStateV2: React.FC<EmptyStateV2Props> = ({
  title = 'No files here yet',
  description = 'Drag and drop files anywhere or tap below to upload straight to your phone.',
  icon = 'folder_open',
  onUploadClick,
  onCreateFolderClick,
  showActions = true,
}) => {
  const { canUpload, canCreateFolder } = usePermissions();

  return (
    <div data-request-status="empty" className="w-full py-16 px-6 flex flex-col items-center justify-center text-center">
      <div className="w-20 h-20 bg-primary-container border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] flex items-center justify-center mb-6">
        <span className="material-symbols-outlined text-4xl text-on-primary-container">{icon}</span>
      </div>
      <h3 className="font-headline font-extrabold text-2xl uppercase tracking-tight text-on-surface mb-2">
        {title}
      </h3>
      <p className="font-body text-sm text-on-surface-variant max-w-md mb-6 leading-relaxed">
        {description}
      </p>

      <div className="flex items-center gap-3">
        {showActions && canUpload && onUploadClick && (
          <button
            onClick={onUploadClick}
            className="flex items-center gap-2 px-5 py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[4px_4px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5"
          >
            <span className="material-symbols-outlined text-[18px]">upload_file</span>
            <span>Upload File</span>
          </button>
        )}
        {showActions && canCreateFolder && onCreateFolderClick && (
          <button
            onClick={onCreateFolderClick}
            className="flex items-center gap-2 px-5 py-2.5 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider shadow-[3px_3px_0px_#1a1a1a] hover:bg-surface-container transition-all active:translate-x-0.5 active:translate-y-0.5"
          >
            <span className="material-symbols-outlined text-[18px]">create_new_folder</span>
            <span>New Folder</span>
          </button>
        )}
      </div>
    </div>
  );
};
