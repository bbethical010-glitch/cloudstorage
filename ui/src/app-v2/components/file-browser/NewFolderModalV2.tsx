import React, { useEffect, useId, useRef, useState } from 'react';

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
        ? failure.message : 'Could not create this folder. Please try again.');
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
    <div className="fixed inset-0 top-0 left-0 right-0 bottom-0 z-50 flex items-center justify-center p-4 bg-gs-text/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="w-full max-w-xl bg-gs-surface border-2 border-gs-border flex flex-col relative select-none animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-gs-primary-subtle px-5 py-3 border-b-2 border-gs-border flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-7 h-7 bg-gs-text text-gs-bg border border-gs-border flex items-center justify-center">
              <span className="material-symbols-outlined text-[18px]">create_new_folder</span>
            </div>
            <h2 id={`${id}-title`} className="font-headline font-extrabold text-base uppercase tracking-tight text-gs-text leading-none">
              Create New Folder
            </h2>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close new folder dialog"
            className="w-7 h-7 bg-gs-surface border-2 border-gs-border text-gs-text flex items-center justify-center font-headline font-bold text-xs hover:bg-gs-error-fill hover:text-gs-on-error transition-all"
            title="Close"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleSubmit} className="p-6 flex flex-col gap-6">
          {error && <div id={`${id}-error`} role="alert" className="p-3 border-2 border-gs-error bg-gs-error-bg text-gs-error text-xs font-bold">{error}</div>}
          {/* Target Directory Path Badge */}
          <div className="flex items-center gap-2.5 p-2.5 bg-gs-surface-2 border-2 border-gs-border">
            <span className="material-symbols-outlined text-[20px] text-gs-text-2">
              subdirectory_arrow_right
            </span>
            <div className="flex flex-col sm:flex-row sm:items-center gap-1 sm:gap-2 min-w-0">
              <span className="font-headline text-[11px] font-bold uppercase tracking-wider text-gs-text-2">
                Destination Node:
              </span>
              <span className="font-mono text-xs font-bold text-gs-text truncate bg-gs-surface px-1.5 py-0.5 border border-gs-border">
                {currentPath || '/'}
              </span>
            </div>
          </div>

          {/* Folder Name Input */}
          <div className="flex flex-col gap-1.5">
            <label
              htmlFor={`${id}-name`}
              className="font-headline text-xs font-extrabold uppercase tracking-wider text-gs-text flex items-center justify-between"
            >
              <span>Folder Name <span className="text-gs-primary-text">*</span></span>
              <span className="text-[10px] font-mono text-gs-text-2 font-semibold">
                {folderName.length} / 64
              </span>
            </label>
            <div className="relative">
              <input
                id={`${id}-name`}
                autoFocus
                disabled={isSubmitting}
                required
                aria-describedby={error ? `${id}-error` : undefined}
                maxLength={64}
                value={folderName}
                onChange={(e) => { setFolderName(e.target.value); setError(null); }}
                placeholder="e.g., Summer Trip 2026"
                className="w-full bg-gs-surface border-2 border-gs-border px-3.5 py-2.5 font-body text-sm text-gs-text placeholder:text-gs-text-2/60 focus:outline-none focus:bg-gs-surface transition-all"
                type="text"
              />
            </div>
            <p className="font-body text-[11px] text-gs-text-2 flex items-center gap-1 mt-0.5">
              <span className="material-symbols-outlined text-[13px] text-gs-text-2">info</span>
              Supports letters, numbers, hyphens, and spaces.
            </p>
          </div>

          {/* Quick Preset Chips */}
          <div className="flex flex-col gap-2">
            <span className="font-headline text-[10px] font-bold uppercase tracking-wider text-gs-text-2">
              Quick Presets / Appends:
            </span>
            <div className="flex flex-wrap gap-2">
              {presets.map((preset) => (
                <button
                  key={preset}
                  type="button"
                  disabled={isSubmitting}
                  onClick={() => handleAppendPreset(preset)}
                  className="px-2.5 py-1 bg-gs-surface-2 border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wide hover:bg-gs-primary hover:text-gs-on-primary transition-all"
                >
                  + {preset}
                </button>
              ))}
            </div>
          </div>

          {/* No folder-creation permission contract exists. Keep the limitation visible. */}
          <div className="border-2 border-gs-border p-3 bg-gs-surface-2/60 flex items-start gap-3">
            <div className="flex flex-col">
              <span className="font-headline text-xs font-bold uppercase tracking-tight text-gs-text">
                Guest permission controls unavailable here
              </span>
              <span className="font-body text-[11px] text-gs-text-2 leading-snug mt-0.5">
                Creating a folder does not configure guest access. Existing server permissions still apply.
              </span>
            </div>
          </div>

          {/* Modal Footer */}
          <div className="pt-2 flex items-center justify-end gap-3 border-t-2 border-gs-border">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-5 py-2.5 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-text hover:text-gs-bg transition-all"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={!folderName.trim() || isSubmitting}
              className="flex items-center gap-2 px-5 py-2.5 bg-gs-primary text-gs-on-primary border-2 border-gs-border font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-gs-text hover:text-gs-bg transition-all disabled:opacity-50"
            >
              <span className="material-symbols-outlined text-[18px]">create_new_folder</span>
              <span>{isSubmitting ? 'Creating...' : 'Create Folder'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};
