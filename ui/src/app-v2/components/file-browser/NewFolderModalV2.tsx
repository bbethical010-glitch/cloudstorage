import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { fieldClass, ModalError, ModalFrame } from '../../components/ui/overlays';

interface NewFolderModalV2Props {
  currentPath: string;
  isOpen: boolean;
  onClose: () => void;
  onCreateFolder: (name: string) => Promise<void> | void;
}

export const NewFolderModalV2: React.FC<NewFolderModalV2Props> = props => !props.isOpen ? null : (
  <NewFolderSession key={props.currentPath} {...props} />
);

const NewFolderSession: React.FC<NewFolderModalV2Props> = ({
  currentPath,
  onClose,
  onCreateFolder,
}) => {
  const [folderName, setFolderName] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inFlight = useRef(false);
  const active = useRef(true);
  const id = useId();

  useEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  const presets = ['Raw Footage', 'Client Review', 'Archive', 'Invoices', 'Selected 2026'];

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const trimmed = folderName.trim();
    if (!trimmed || inFlight.current) return;
    inFlight.current = true;
    setError(null);
    setIsSubmitting(true);
    try {
      await onCreateFolder(trimmed);
      if (active.current) onClose();
    } catch (failure) {
      if (active.current) setError(failure instanceof Error && failure.message.trim()
        ? failure.message : "Couldn't create this folder. Try again.");
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  const handleAppendPreset = (preset: string) => {
    setFolderName((prev) => (prev ? `${prev} - ${preset}` : preset).slice(0, 64));
    setError(null);
  };

  return (
    <ModalFrame title="New folder" titleId={`${id}-title`} icon="folder-plus" tint="bg-gs-tint-mustard" closeLabel="Close new folder dialog" onClose={onClose} busy={isSubmitting}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-5 px-6 pt-4 pb-6">
        {error && <ModalError id={`${id}-error`}>{error}</ModalError>}
        <p className="flex min-w-0 items-center gap-2 text-sm text-gs-text-2">
          <AppIcon name="corner-down-right" size={18} className="shrink-0" />
          In: <span className="truncate font-semibold text-gs-text">{currentPath || '/'}</span>
        </p>

        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between font-headline text-sm font-semibold text-gs-text">
            <label htmlFor={`${id}-name`}>Folder name <span className="text-gs-primary-text">*</span></label>
            <span className="font-body text-xs font-normal tabular-nums text-gs-text-2">{folderName.length} / 64</span>
          </div>
          <input
            id={`${id}-name`}
            autoFocus
            disabled={isSubmitting}
            required
            aria-describedby={error ? `${id}-error` : undefined}
            maxLength={64}
            value={folderName}
            onChange={(e) => { setFolderName(e.target.value); setError(null); }}
            placeholder="For example, Summer trip"
            className={fieldClass}
            type="text"
          />
          <p className="text-xs text-gs-text-2">Letters, numbers, spaces and hyphens.</p>
        </div>

        <div className="flex flex-col gap-2">
          <span className="font-headline text-sm font-semibold text-gs-text">Ideas:</span>
          <div className="flex flex-wrap gap-2">
            {presets.map((preset) => (
              <Button key={preset} size="sm" disabled={isSubmitting} onClick={() => handleAppendPreset(preset)}>+ {preset}</Button>
            ))}
          </div>
        </div>

        {/* No folder-creation permission contract exists. Keep the limitation visible. */}
        <div className="rounded-gs-input bg-gs-surface-2 p-3 text-sm">
          <span className="block font-headline font-semibold text-gs-text">Who can see it</span>
          <span className="text-gs-text-2">It follows the same sharing rules as the folder it’s in.</span>
        </div>

        <div className="flex items-center justify-end gap-3 pr-[3px]">
          <Button onClick={onClose} disabled={isSubmitting}>Cancel</Button>
          <Button type="submit" variant="primary" icon="folder-plus" disabled={!folderName.trim() || isSubmitting}>{isSubmitting ? 'Creating…' : 'Create folder'}</Button>
        </div>
      </form>
    </ModalFrame>
  );
};
