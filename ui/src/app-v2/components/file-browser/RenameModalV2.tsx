import React, { useEffect, useId, useRef, useState } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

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
        ? failure.message : 'Could not rename this item. Please try again.');
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  const formattedSize = item.isDirectory ? 'Folder' : `${(item.size / (1024 * 1024)).toFixed(1)} MB`;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-primary/45 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="relative w-full max-w-xl bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Header Bar */}
        <div className="bg-primary text-on-primary px-5 py-3 border-b-2 border-primary flex items-center justify-between select-none">
          <div className="flex items-center gap-2.5">
            <span className="material-symbols-outlined text-primary-fixed text-[20px] animate-flame">
              edit_note
            </span>
            <h2 id={`${id}-title`} className="font-headline font-extrabold text-sm sm:text-base tracking-tight uppercase leading-none">
              RENAME {item.isDirectory ? 'FOLDER' : 'FILE'}
            </h2>
            <span className="ml-2 text-[10px] font-headline font-bold uppercase px-1.5 py-0.5 border border-primary bg-primary-container text-on-primary-container">
              FS NODE
            </span>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close rename dialog"
            className="w-7 h-7 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs uppercase shadow-[2px_2px_0px_#ffcc00] hover:bg-secondary hover:text-surface transition-all active:translate-x-0.5 active:translate-y-0.5"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleSubmit} className="p-6 sm:p-7 flex flex-col gap-6 bg-surface-bright">
          {error && <div id={`${id}-error`} role="alert" className="p-3 border-2 border-error bg-error-container text-error text-xs font-bold">{error}</div>}
          {/* Target File Card */}
          <div className="p-4 bg-surface border-2 border-primary shadow-[3px_3px_0px_#1a1a1a] flex items-center gap-4">
            <div className="w-12 h-12 bg-secondary border-2 border-primary flex items-center justify-center shrink-0 shadow-[2px_2px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-surface text-[28px]">
                {item.isDirectory ? 'folder' : 'description'}
              </span>
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2 mb-1">
                <span className="text-[10px] font-headline font-extrabold uppercase px-1.5 py-0.2 bg-secondary-fixed text-on-secondary-fixed border border-primary">
                  ORIGINAL TARGET
                </span>
                <span className="text-[11px] font-headline font-bold text-on-surface-variant uppercase truncate">
                  {item.path}
                </span>
              </div>
              <div className="font-headline font-bold text-sm sm:text-base text-on-surface truncate uppercase tracking-tight">
                {item.name}
              </div>
              <div className="flex items-center gap-3 text-xs font-headline font-semibold text-on-surface-variant mt-0.5">
                <span>Size: <strong className="text-on-surface font-bold">{formattedSize}</strong></span>
              </div>
            </div>
          </div>

          {/* Form Field */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <label
                htmlFor={`${id}-name`}
                className="font-headline font-extrabold text-xs sm:text-sm uppercase tracking-wider text-on-surface flex items-center gap-1.5"
              >
                <span>NEW NAME</span>
                <span className="text-secondary">*</span>
              </label>
              <span className="text-[11px] font-headline font-semibold uppercase text-on-surface-variant">
                {baseName.length} chars
              </span>
            </div>

            {/* Smart input with locked extension badge */}
            <div className="flex items-stretch border-2 border-primary bg-surface-container-lowest shadow-[4px_4px_0px_#1a1a1a] focus-within:shadow-[4px_4px_0px_#e63b2e] focus-within:border-secondary transition-all">
              <div className="flex items-center pl-3 pr-1 text-on-surface-variant select-none">
                <span className="material-symbols-outlined text-[20px]">edit</span>
              </div>
              <input
                id={`${id}-name`}
                autoFocus
                required
                disabled={isSubmitting}
                aria-describedby={error ? `${id}-error` : undefined}
                value={baseName}
                onChange={(e) => { setBaseName(e.target.value); setError(null); }}
                className="w-full py-2.5 px-2 bg-transparent font-headline font-bold text-sm sm:text-base text-on-surface focus:outline-none"
                type="text"
              />
              {extension && (
                <div
                  className="flex items-center gap-1.5 px-3.5 bg-primary-container text-on-primary-container border-l-2 border-primary select-none shrink-0 font-headline font-extrabold text-sm uppercase tracking-wider"
                  title="Existing file extension is preserved"
                >
                  <span className="material-symbols-outlined text-[16px]">lock</span>
                  <span>{extension}</span>
                </div>
              )}
            </div>

            {extension && (
              <div className="mt-2 p-3 bg-surface border-2 border-primary shadow-[2px_2px_0px_#1a1a1a] flex items-start gap-2.5">
                <span className="material-symbols-outlined text-tertiary text-[20px] shrink-0 mt-0.5">info</span>
                <p className="text-xs font-body text-on-surface leading-relaxed">
                  The extension <strong className="font-headline font-bold text-on-surface bg-surface-container-high px-1 py-0.5 border border-primary">{extension}</strong> is preserved when renaming this file.
                </p>
              </div>
            )}
          </div>

          {/* Modal Footer */}
          <div className="bg-surface-container-high p-4 border-2 border-primary flex items-center justify-end gap-3 -mx-2 -mb-2">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-5 py-2.5 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[3px_3px_0px_#1a1a1a]"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={!baseName.trim() || isSubmitting}
              className="flex items-center gap-2 px-6 py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#ffcc00] disabled:opacity-50"
            >
              <span className="material-symbols-outlined text-[18px]">check</span>
              <span>{isSubmitting ? 'Saving...' : 'Save New Name'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
