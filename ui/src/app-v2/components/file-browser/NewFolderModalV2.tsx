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
    <div className="fixed inset-0 top-0 left-0 right-0 bottom-0 z-50 flex items-center justify-center p-4 bg-primary/40 backdrop-blur-sm">
      <div role="dialog" aria-modal="true" aria-labelledby={`${id}-title`} aria-busy={isSubmitting} className="w-full max-w-xl bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col relative select-none animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-primary-container px-5 py-3 border-b-2 border-primary flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-7 h-7 bg-primary text-primary-fixed border border-primary flex items-center justify-center shadow-[1.5px_1.5px_0px_#1a1a1a]">
              <span className="material-symbols-outlined text-[18px]">create_new_folder</span>
            </div>
            <h2 id={`${id}-title`} className="font-headline font-extrabold text-base uppercase tracking-tight text-on-primary-container leading-none">
              Create New Folder
            </h2>
          </div>
          <button
            onClick={onClose}
            disabled={isSubmitting}
            aria-label="Close new folder dialog"
            className="w-7 h-7 bg-surface-container-lowest border-2 border-primary text-primary flex items-center justify-center font-headline font-bold text-xs shadow-[2px_2px_0px_#1a1a1a] hover:bg-secondary hover:text-surface transition-all active:translate-x-0.5 active:translate-y-0.5"
            title="Close"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleSubmit} className="p-6 flex flex-col gap-6">
          {error && <div id={`${id}-error`} role="alert" className="p-3 border-2 border-error bg-error-container text-error text-xs font-bold">{error}</div>}
          {/* Target Directory Path Badge */}
          <div className="flex items-center gap-2.5 p-2.5 bg-surface-container-low border-2 border-primary shadow-[2px_2px_0px_#1a1a1a]">
            <span className="material-symbols-outlined text-[20px] text-on-surface-variant">
              subdirectory_arrow_right
            </span>
            <div className="flex flex-col sm:flex-row sm:items-center gap-1 sm:gap-2 min-w-0">
              <span className="font-headline text-[11px] font-bold uppercase tracking-wider text-on-surface-variant">
                Destination Node:
              </span>
              <span className="font-mono text-xs font-bold text-primary truncate bg-surface-bright px-1.5 py-0.5 border border-primary">
                {currentPath || '/'}
              </span>
            </div>
          </div>

          {/* Folder Name Input */}
          <div className="flex flex-col gap-1.5">
            <label
              htmlFor={`${id}-name`}
              className="font-headline text-xs font-extrabold uppercase tracking-wider text-on-surface flex items-center justify-between"
            >
              <span>Folder Name <span className="text-secondary">*</span></span>
              <span className="text-[10px] font-mono text-on-surface-variant font-semibold">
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
                className="w-full bg-surface-bright border-2 border-primary px-3.5 py-2.5 font-body text-sm text-on-surface placeholder:text-on-surface-variant/60 focus:outline-none shadow-[3px_3px_0px_#1a1a1a] focus:bg-surface-container-lowest transition-all"
                type="text"
              />
            </div>
            <p className="font-body text-[11px] text-on-surface-variant flex items-center gap-1 mt-0.5">
              <span className="material-symbols-outlined text-[13px] text-on-surface-variant">info</span>
              Supports letters, numbers, hyphens, and spaces.
            </p>
          </div>

          {/* Quick Preset Chips */}
          <div className="flex flex-col gap-2">
            <span className="font-headline text-[10px] font-bold uppercase tracking-wider text-on-surface-variant">
              Quick Presets / Appends:
            </span>
            <div className="flex flex-wrap gap-2">
              {presets.map((preset) => (
                <button
                  key={preset}
                  type="button"
                  disabled={isSubmitting}
                  onClick={() => handleAppendPreset(preset)}
                  className="px-2.5 py-1 bg-surface-container-low border-2 border-primary font-headline text-xs font-bold uppercase tracking-wide hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[2px_2px_0px_#1a1a1a]"
                >
                  + {preset}
                </button>
              ))}
            </div>
          </div>

          {/* No folder-creation permission contract exists. Keep the limitation visible. */}
          <div className="border-2 border-primary p-3 bg-surface-container-low/60 flex items-start gap-3 shadow-[2px_2px_0px_#1a1a1a]">
            <div className="flex flex-col">
              <span className="font-headline text-xs font-bold uppercase tracking-tight text-on-surface">
                Guest permission controls unavailable here
              </span>
              <span className="font-body text-[11px] text-on-surface-variant leading-snug mt-0.5">
                Creating a folder does not configure guest access. Existing server permissions still apply.
              </span>
            </div>
          </div>

          {/* Modal Footer */}
          <div className="pt-2 flex items-center justify-end gap-3 border-t-2 border-surface-container-high">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-5 py-2.5 bg-surface-container-lowest text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[3px_3px_0px_#1a1a1a]"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={!folderName.trim() || isSubmitting}
              className="flex items-center gap-2 px-5 py-2.5 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#1a1a1a] disabled:opacity-50"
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
