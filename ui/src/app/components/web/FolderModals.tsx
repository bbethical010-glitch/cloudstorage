import { useState, useEffect } from "react";
import { Folder, FileEdit } from "lucide-react";
import { Button } from "../ui/button";
import { Input } from "../ui/input";

export function CreateFolderModal({
  isOpen,
  onClose,
  onCreate
}: {
  isOpen: boolean;
  onClose: () => void;
  onCreate: (name: string) => void;
}) {
  const [name, setName] = useState("");

  useEffect(() => {
    if (isOpen) setName("");
  }, [isOpen]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-[150] flex items-center justify-center bg-[var(--esc-ink)]/40 p-4" onClick={onClose}>
      <div className="w-full max-w-md rounded-[24px] border border-[var(--esc-border)] bg-[var(--esc-surface)] p-6 shadow-xl" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--esc-secondary)]">
            <Folder className="h-6 w-6 text-[var(--esc-primary)]" />
          </div>
          <h2 className="text-xl font-bold text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-display)' }}>Create New Folder</h2>
        </div>

        <div className="space-y-4">
          <div>
            <label className="text-sm font-medium text-[var(--esc-muted)] mb-1.5 block">Folder Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Documents, Photos"
              className="bg-[var(--esc-canvas)] border-[var(--esc-border)] text-[var(--esc-ink)] rounded-xl h-12 text-base px-4"
              autoFocus
              onKeyDown={(e) => {
                if (e.key === "Enter" && name.trim()) {
                  onCreate(name.trim());
                  onClose();
                }
              }}
            />
          </div>

          <div className="flex justify-end gap-3 mt-6">
            <Button variant="ghost" onClick={onClose} className="text-[var(--esc-muted)] hover:text-[var(--esc-ink)] rounded-xl h-11 px-4">Cancel</Button>
            <Button
              variant="default"
              onClick={() => {
                if (name.trim()) {
                  onCreate(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim()}
              className="bg-[var(--esc-primary)] text-white hover:bg-[var(--esc-primary)]/90 rounded-xl h-11 px-6 active:scale-[0.96] transition-transform font-medium"
            >
              Create Folder
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}

export function RenameModal({
  isOpen,
  initialName,
  onClose,
  onRename
}: {
  isOpen: boolean;
  initialName: string;
  onClose: () => void;
  onRename: (newName: string) => void;
}) {
  const [name, setName] = useState(initialName);

  useEffect(() => {
    if (isOpen) setName(initialName);
  }, [isOpen, initialName]);

  if (!isOpen) return null;

  return (
    <div className="fixed inset-0 z-[150] flex items-center justify-center bg-[var(--esc-ink)]/40 p-4" onClick={onClose}>
      <div className="w-full max-w-md rounded-[24px] border border-[var(--esc-border)] bg-[var(--esc-surface)] p-6 shadow-xl" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--esc-secondary)]">
            <FileEdit className="h-6 w-6 text-[var(--esc-primary)]" />
          </div>
          <h2 className="text-xl font-bold text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-display)' }}>Rename Item</h2>
        </div>

        <div className="space-y-4">
          <div>
            <label className="text-sm font-medium text-[var(--esc-muted)] mb-1.5 block">New Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="bg-[var(--esc-canvas)] border-[var(--esc-border)] text-[var(--esc-ink)] rounded-xl h-12 text-base px-4"
              autoFocus
              onKeyDown={(e) => {
                if (e.key === "Enter" && name.trim() && name.trim() !== initialName) {
                  onRename(name.trim());
                  onClose();
                }
              }}
            />
          </div>

          <div className="flex justify-end gap-3 mt-6">
            <Button variant="ghost" onClick={onClose} className="text-[var(--esc-muted)] hover:text-[var(--esc-ink)] rounded-xl h-11 px-4">Cancel</Button>
            <Button
              variant="default"
              onClick={() => {
                if (name.trim() && name.trim() !== initialName) {
                  onRename(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim() || name.trim() === initialName}
              className="bg-[var(--esc-primary)] text-white hover:bg-[var(--esc-primary)]/90 rounded-xl h-11 px-6 active:scale-[0.96] transition-transform font-medium"
            >
              Save Changes
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}
