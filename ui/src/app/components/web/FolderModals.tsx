import { useState, useEffect } from "react";
import { Folder, FileEdit, X } from "lucide-react";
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
    <div className="fixed inset-0 z-[150] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onClose}>
      <div className="w-full max-w-md rounded-lg border border-[var(--color-charcoal-ink)] bg-[var(--color-frost-white)] p-6 shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px]" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-[var(--color-sky-crayon)]/10">
            <Folder className="h-5 w-5 text-[var(--color-sky-crayon)]" />
          </div>
          <h2 className="text-lg font-bold text-[var(--color-charcoal-ink)]">Create New Folder</h2>
        </div>

        <div className="space-y-4">
          <div>
            <label className="text-xs font-medium text-[var(--color-pencil-gray)] mb-1 block">Folder Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Documents, Photos"
              className="bg-[var(--color-cream-paper)] border-[var(--color-charcoal-ink)] text-[var(--color-charcoal-ink)]"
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
            <Button variant="ghost" onClick={onClose} className="text-[var(--color-pencil-gray)] hover:text-[var(--color-charcoal-ink)]">Cancel</Button>
            <Button
              variant="default"
              onClick={() => {
                if (name.trim()) {
                  onCreate(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim()}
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
    <div className="fixed inset-0 z-[150] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onClose}>
      <div className="w-full max-w-md rounded-lg border border-[var(--color-charcoal-ink)] bg-[var(--color-frost-white)] p-6 shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px]" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-[var(--color-mint-sketch)]/10">
            <FileEdit className="h-5 w-5 text-[var(--color-mint-sketch)]" />
          </div>
          <h2 className="text-lg font-bold text-[var(--color-charcoal-ink)]">Rename Item</h2>
        </div>

        <div className="space-y-4">
          <div>
            <label className="text-xs font-medium text-[var(--color-pencil-gray)] mb-1 block">New Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="bg-[var(--color-cream-paper)] border-[var(--color-charcoal-ink)] text-[var(--color-charcoal-ink)]"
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
            <Button variant="ghost" onClick={onClose} className="text-[var(--color-pencil-gray)] hover:text-[var(--color-charcoal-ink)]">Cancel</Button>
            <Button
              variant="default"
              onClick={() => {
                if (name.trim() && name.trim() !== initialName) {
                  onRename(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim() || name.trim() === initialName}
              className="bg-[var(--color-mint-sketch)] text-[var(--color-frost-white)] hover:bg-[var(--color-mint-sketch)]/90"
            >
              Save Changes
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}
