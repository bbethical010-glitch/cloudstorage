import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { FileTile } from '../../components/ui/FileTile';
import { ModalError, ModalFrame } from '../../components/ui/overlays';
import type { FileNode } from '../../../../src/app/components/web/console/types';
import { formatSize } from '../../lib/formatSize';

interface RenameModalV2Props {
  item: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onRename: (item: FileNode, newName: string) => Promise<void> | void;
}

export const RenameModalV2: React.FC<RenameModalV2Props> = props => !props.isOpen || !props.item ? null : (
  <RenameSession key={JSON.stringify([props.item.id, props.item.path, props.item.name, props.item.isDirectory])} {...props} item={props.item} />
);

const RenameSession: React.FC<RenameModalV2Props & { item: FileNode }> = ({
  item,
  onClose,
  onRename,
}) => {
  const lastDot = item.isDirectory ? -1 : item.name.lastIndexOf('.');
  const extension = lastDot > 0 ? item.name.substring(lastDot) : '';
  const [baseName, setBaseName] = useState(lastDot > 0 ? item.name.substring(0, lastDot) : item.name);
  const [isSubmitting, setIsSubmitting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const inFlight = useRef(false);
  const active = useRef(true);
  const id = useId();

  useEffect(() => {
    active.current = true;
    return () => { active.current = false; };
  }, []);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const finalName = extension ? `${baseName.trim()}${extension}` : baseName.trim();
    if (!baseName.trim() || inFlight.current) return;
    inFlight.current = true;
    setError(null);
    setIsSubmitting(true);
    try {
      await onRename(item, finalName);
      if (active.current) onClose();
    } catch (failure) {
      if (active.current) setError(failure instanceof Error && failure.message.trim()
        ? failure.message : "Couldn't rename this. Try again.");
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  const formattedSize = item.isDirectory ? 'Folder' : formatSize(item.size);

  return (
    <ModalFrame title={`Rename ${item.isDirectory ? 'folder' : 'file'}`} titleId={`${id}-title`} icon="file-pen-line" closeLabel="Close rename dialog" onClose={onClose} busy={isSubmitting}>
      <form onSubmit={handleSubmit} className="flex flex-col gap-5 px-6 pt-4 pb-6">
        {error && <ModalError id={`${id}-error`}>{error}</ModalError>}
        <div className="flex items-center gap-3 rounded-gs-input bg-gs-surface-2 p-3">
          <FileTile name={item.name} isDirectory={item.isDirectory} size="lg" />
          <div className="min-w-0 flex-1">
            <div className="text-xs text-gs-text-2">Now called</div>
            <div className="truncate font-headline text-base font-semibold text-gs-text">{item.name}</div>
            <div className="truncate text-xs text-gs-text-2">{item.path} · Size: {formattedSize}</div>
          </div>
        </div>

        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between font-headline text-sm font-semibold text-gs-text">
            <label htmlFor={`${id}-name`}>New name <span className="text-gs-primary-text">*</span></label>
            <span className="font-body text-xs font-normal tabular-nums text-gs-text-2">{baseName.length} chars</span>
          </div>
          <div className="flex h-11 items-stretch overflow-clip rounded-gs-input border-2 border-gs-outline bg-gs-surface focus-within:outline-2 focus-within:outline-offset-2 focus-within:outline-gs-focus">
            <input
              id={`${id}-name`}
              autoFocus
              required
              disabled={isSubmitting}
              aria-describedby={error ? `${id}-error` : undefined}
              value={baseName}
              onChange={(e) => { setBaseName(e.target.value); setError(null); }}
              className="w-full min-w-0 bg-transparent px-3 text-[15px] text-gs-text outline-none"
              type="text"
            />
            {extension && (
              <span title="The file type stays the same" className="flex shrink-0 items-center gap-1.5 border-l-2 border-gs-outline bg-gs-surface-2 px-3 font-headline text-sm font-semibold text-gs-text select-none">
                <AppIcon name="lock" size={16} />
                <span>{extension}</span>
              </span>
            )}
          </div>
          {extension && <p className="text-xs text-gs-text-2">The extension <strong className="font-semibold text-gs-text">{extension}</strong> is preserved when renaming this file.</p>}
        </div>

        <div className="flex items-center justify-end gap-3 pr-[3px]">
          <Button onClick={onClose} disabled={isSubmitting}>Cancel</Button>
          <Button type="submit" variant="primary" icon="check" disabled={!baseName.trim() || isSubmitting}>{isSubmitting ? 'Saving…' : 'Save new name'}</Button>
        </div>
      </form>
    </ModalFrame>
  );
};
