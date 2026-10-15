import React, { useState, useEffect } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface RenameModalV2Props {
  item: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onRename: (item: FileNode, newName: string) => Promise<void> | void;
}

export const RenameModalV2: React.FC<RenameModalV2Props> = ({
  item,
  isOpen,
  onClose,
  onRename,
}) => {
  const [baseName, setBaseName] = useState('');
  const [extension, setExtension] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  useEffect(() => {
    if (item) {
      if (item.isDirectory) {
        setBaseName(item.name);
        setExtension('');
      } else {
        const lastDot = item.name.lastIndexOf('.');
        if (lastDot > 0) {
          setBaseName(item.name.substring(0, lastDot));
          setExtension(item.name.substring(lastDot));
        } else {
          setBaseName(item.name);
          setExtension('');
        }
      }
    }
  }, [item]);

  if (!isOpen || !item) return null;

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const finalName = extension ? `${baseName.trim()}${extension}` : baseName.trim();
    if (!finalName) return;
    setIsSubmitting(true);
    try {
      await onRename(item, finalName);
      onClose();
    } finally {
      setIsSubmitting(false);
    }
  };

  const formattedSize = item.size ? `${(item.size / (1024 * 1024)).toFixed(1)} MB` : 'Folder';

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-primary/45 backdrop-blur-sm">
      <div className="relative w-full max-w-xl bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in zoom-in-95 duration-150">
        {/* Header Bar */}
        <div className="bg-primary text-on-primary px-5 py-3 border-b-2 border-primary flex items-center justify-between select-none">
          <div className="flex items-center gap-2.5">
            <span className="material-symbols-outlined text-primary-fixed text-[20px] animate-flame">
              edit_note
            </span>
            <h2 className="font-headline font-extrabold text-sm sm:text-base tracking-tight uppercase leading-none">
              RENAME {item.isDirectory ? 'FOLDER' : 'FILE'}
            </h2>
            <span className="ml-2 text-[10px] font-headline font-bold uppercase px-1.5 py-0.5 border border-primary bg-primary-container text-on-primary-container">
              FS NODE
            </span>
          </div>
          <button
            onClick={onClose}
            className="w-7 h-7 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs uppercase shadow-[2px_2px_0px_#ffcc00] hover:bg-secondary hover:text-surface transition-all active:translate-x-0.5 active:translate-y-0.5"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleSubmit} className="p-6 sm:p-7 flex flex-col gap-6 bg-surface-bright">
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
                htmlFor="rename-input"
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
                id="rename-input"
                autoFocus
                value={baseName}
                onChange={(e) => setBaseName(e.target.value)}
                className="w-full py-2.5 px-2 bg-transparent font-headline font-bold text-sm sm:text-base text-on-surface focus:outline-none"
                type="text"
              />
              {extension && (
                <div
                  className="flex items-center gap-1.5 px-3.5 bg-primary-container text-on-primary-container border-l-2 border-primary select-none shrink-0 font-headline font-extrabold text-sm uppercase tracking-wider"
                  title="Extension locked to prevent file corruption"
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
                  The extension <strong className="font-headline font-bold text-on-surface bg-surface-container-high px-1 py-0.5 border border-primary">{extension}</strong> is locked to ensure the file remains openable on your phone and browser.
                </p>
              </div>
            )}
          </div>

          {/* Modal Footer */}
          <div className="bg-surface-container-high p-4 border-2 border-primary flex items-center justify-end gap-3 -mx-2 -mb-2">
            <button
              type="button"
              onClick={onClose}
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
