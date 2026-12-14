import React, { useEffect, useId, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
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
        ? failure.message : "Couldn't rename this. Try again.");
    } finally {
      inFlight.current = false;
      if (active.current) setIsSubmitting(false);
    }
  };

  const formattedSize = item.isDirectory ? 'Folder' : `${(item.size / (1024 * 1024)).toFixed(1)} MB`;

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-gs-text/45 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="relative w-full max-w-xl bg-gs-surface border border-gs-border flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Header Bar */}
        <div className="bg-gs-text text-gs-bg px-5 py-3 border-b border-gs-border flex items-center justify-between select-none">
          <div className="flex items-center gap-2.5">
            <AppIcon name="file-pen-line" size={20} className="text-gs-bg animate-flame" />
            <h2 id={`${id}-title`} className=" font-semibold text-sm sm:text-base leading-none">
              Rename {item.isDirectory ? 'folder' : 'file'}
            </h2>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close rename dialog"
            className="w-7 h-7 bg-gs-surface border border-gs-border text-gs-text flex items-center justify-center font-bold text-xs hover:bg-gs-error-fill hover:text-gs-on-error transition-all"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleSubmit} className="p-6 sm:p-7 flex flex-col gap-6 bg-gs-surface">
          {error && <div id={`${id}-error`} role="alert" className="p-3 border border-gs-error bg-gs-error-bg text-gs-error text-xs font-bold">{error}</div>}
          {/* Target File Card */}
          <div className="p-4 bg-gs-bg border border-gs-border flex items-center gap-4">
            <div className="w-12 h-12 bg-gs-error-bg border border-gs-border flex items-center justify-center shrink-0">
              <AppIcon name={item.isDirectory ? 'folder' : 'file-text'} size={28} className="text-gs-bg" />
            </div>
            <div className="min-w-0 flex-1">
              <div className="flex items-center gap-2 mb-1">
                <span className="text-[10px] font-semibold px-1.5 py-0.2 bg-gs-error-bg text-gs-error border border-gs-border">
                  Now called
                </span>
                <span className="text-[11px] font-bold text-gs-text-2 truncate">
                  {item.path}
                </span>
              </div>
              <div className=" font-bold text-sm sm:text-base text-gs-text truncate ">
                {item.name}
              </div>
              <div className="flex items-center gap-3 text-xs font-semibold text-gs-text-2 mt-0.5">
                <span>Size: <strong className="text-gs-text font-bold">{formattedSize}</strong></span>
              </div>
            </div>
          </div>

          {/* Form Field */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <label
                htmlFor={`${id}-name`}
                className=" font-semibold text-xs sm:text-sm text-gs-text flex items-center gap-1.5"
              >
                <span>New name</span>
                <span className="text-gs-primary-text">*</span>
              </label>
              <span className="text-[11px] font-semibold text-gs-text-2">
                {baseName.length} chars
              </span>
            </div>

            {/* Smart input with locked extension badge */}
            <div className="flex items-stretch border border-gs-border bg-gs-surface focus-within:border-gs-primary transition-all">
              <div className="flex items-center pl-3 pr-1 text-gs-text-2 select-none">
                <AppIcon name="pencil" size={20} />
              </div>
              <input
                id={`${id}-name`}
                autoFocus
                required
                disabled={isSubmitting}
                aria-describedby={error ? `${id}-error` : undefined}
                value={baseName}
                onChange={(e) => { setBaseName(e.target.value); setError(null); }}
                className="w-full py-2.5 px-2 bg-transparent font-bold text-sm sm:text-base text-gs-text focus:outline-none"
                type="text"
              />
              {extension && (
                <div
                  className="flex items-center gap-1.5 px-3.5 bg-gs-primary-subtle text-gs-primary-text border-l border-gs-border select-none shrink-0 font-semibold text-sm "
                  title="The file type stays the same"
                >
                  <AppIcon name="lock" size={16} />
                  <span>{extension}</span>
                </div>
              )}
            </div>

            {extension && (
              <div className="mt-2 p-3 bg-gs-bg border border-gs-border flex items-start gap-2.5">
                <AppIcon name="info" size={20} className="text-gs-info shrink-0 mt-0.5" />
                <p className="text-xs font-body text-gs-text leading-relaxed">
                  The extension <strong className=" font-bold text-gs-text bg-gs-surface-3 px-1 py-0.5 border border-gs-border">{extension}</strong> is preserved when renaming this file.
                </p>
              </div>
            )}
          </div>

          {/* Modal Footer */}
          <div className="bg-gs-surface-3 p-4 border border-gs-border flex items-center justify-end gap-3 -mx-2 -mb-2">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-5 py-2.5 bg-gs-surface text-gs-text border border-gs-border text-xs font-bold hover:bg-gs-surface-2 transition-all"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={!baseName.trim() || isSubmitting}
              className="flex items-center gap-2 px-6 py-2.5 bg-gs-text text-gs-bg border border-gs-border text-xs font-semibold hover:bg-gs-primary hover:text-gs-on-primary transition-all disabled:opacity-50"
            >
              <AppIcon name="check" size={18} />
              <span>{isSubmitting ? 'Saving…' : 'Save new name'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
