import { useState } from "react";
import { AlertCircle, Move, Trash2 } from "lucide-react";
import { Button } from "../../ui/button";
import { Input } from "../../ui/input";
import { FileNode } from "./types";

export function DeleteConfirmModal({
  file,
  onConfirm,
  onCancel,
  skipConfirm,
  setSkipConfirm,
}: {
  file: FileNode;
  onConfirm: () => void;
  onCancel: () => void;
  skipConfirm: boolean;
  setSkipConfirm: (v: boolean) => void;
}) {
  const [confirmed, setConfirmed] = useState(false);

  return (
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-lg border border-[var(--color-charcoal-ink)] bg-[var(--color-frost-white)] p-6 shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px]" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-[var(--color-coral-sketch)]/10">
          <AlertCircle className="h-6 w-6 text-[var(--color-coral-sketch)]" />
        </div>
        <h2 className="text-xl font-bold text-[var(--color-charcoal-ink)]">
          {file.isDirectory ? "Delete folder and all contents?" : "Delete this file?"}
        </h2>
        <p className="mt-3 break-all rounded-lg border border-[var(--color-charcoal-ink)] bg-[var(--color-cream-paper)] px-3 py-2 text-sm text-[var(--color-charcoal-ink)]">
          {file.name}
        </p>
        {file.isDirectory && (
          <p className="mt-4 text-sm leading-relaxed text-[var(--color-coral-sketch)]">
            This will permanently delete the folder and everything inside it. This action cannot be undone.
          </p>
        )}
        <div className="mt-5 space-y-3">
          <label className="flex items-center gap-3 text-sm text-[var(--color-pencil-gray)] cursor-pointer">
            <input
              type="checkbox"
              checked={confirmed}
              onChange={(e) => setConfirmed(e.target.checked)}
              className="h-4 w-4 rounded border-[var(--color-charcoal-ink)] bg-[var(--color-cream-paper)]"
            />
            I understand this cannot be undone
          </label>
          <label className="flex items-center gap-3 text-sm text-[var(--color-pencil-gray)] cursor-pointer opacity-70 hover:opacity-100 transition-opacity">
            <input
              type="checkbox"
              checked={skipConfirm}
              onChange={(e) => setSkipConfirm(e.target.checked)}
              className="h-4 w-4 rounded border-[var(--color-charcoal-ink)] bg-[var(--color-cream-paper)]"
            />
            Don't show this confirmation again
          </label>
        </div>

        <div className="mt-6 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[var(--color-pencil-gray)] hover:text-[var(--color-charcoal-ink)]">
            Cancel
          </Button>
          <Button
            variant="destructive"
            onClick={onConfirm}
            disabled={!confirmed}
            className="rounded-lg"
          >
            {file.isDirectory ? "Delete Folder" : "Delete File"}
          </Button>
        </div>
      </div>
    </div>
  );
}

export function BulkActionModal({
  action,
  items,
  onConfirm,
  onCancel,
}: {
  action: 'move' | 'delete';
  items: FileNode[];
  onConfirm: (dest?: string) => void;
  onCancel: () => void;
}) {
  const [dest, setDest] = useState("");

  return (
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-black/70 backdrop-blur-sm p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-lg border border-[var(--color-charcoal-ink)] bg-[var(--color-frost-white)] p-6 shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px]" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-[var(--color-sky-crayon)]/10">
          {action === 'move' ? <Move className="h-6 w-6 text-[var(--color-sky-crayon)]" /> : <Trash2 className="h-6 w-6 text-[var(--color-coral-sketch)]" />}
        </div>
        <h2 className="text-xl font-bold text-[var(--color-charcoal-ink)]">
          {action === 'move' ? "Move Items" : "Bulk Delete"}
        </h2>
        <p className="mt-2 text-sm text-[var(--color-pencil-gray)]">
          {action === 'move'
            ? `Move ${items.length} selected item(s) to a new location.`
            : `Permanently delete ${items.length} selected item(s).`}
        </p>

        {action === 'move' && (
          <div className="mt-6 space-y-2">
            <label className="text-xs font-medium text-[var(--color-pencil-gray)] uppercase tracking-wider">Destination Path</label>
            <Input
              placeholder="e.g. Documents/Work"
              value={dest}
              onChange={(e) => setDest(e.target.value)}
              className="bg-[var(--color-cream-paper)] border-[var(--color-charcoal-ink)] text-[var(--color-charcoal-ink)]"
            />
          </div>
        )}

        <div className="mt-8 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[var(--color-pencil-gray)] hover:text-[var(--color-charcoal-ink)]">
            Cancel
          </Button>
          <Button
            variant={action === 'move' ? 'default' : 'destructive'}
            onClick={() => onConfirm(dest)}
            disabled={action === 'move' && !dest}
            className="rounded-lg"
          >
            {action === 'move' ? "Move Items" : "Delete All"}
          </Button>
        </div>
      </div>
    </div>
  );
}
