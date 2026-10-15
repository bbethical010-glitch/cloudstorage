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
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-[var(--esc-ink)]/40 p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-[24px] border border-[var(--esc-border)] bg-[var(--esc-surface)] p-6 shadow-xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--esc-error)]/10">
          <AlertCircle className="h-6 w-6 text-[var(--esc-error)]" />
        </div>
        <h2 className="text-xl font-bold text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-display)' }}>
          {file.isDirectory ? "Delete folder and all contents?" : "Delete this file?"}
        </h2>
        <p className="mt-3 break-all rounded-xl border border-[var(--esc-border)] bg-[var(--esc-canvas)] px-3 py-2 text-sm text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-mono)' }}>
          {file.name}
        </p>
        {file.isDirectory && (
          <p className="mt-4 text-sm leading-relaxed text-[var(--esc-error)]">
            This will permanently delete the folder and everything inside it. This action cannot be undone.
          </p>
        )}
        <div className="mt-5 space-y-3">
          <label className="flex items-center gap-3 text-sm text-[var(--esc-ink)] cursor-pointer">
            <input
              type="checkbox"
              checked={confirmed}
              onChange={(e) => setConfirmed(e.target.checked)}
              className="h-4 w-4 rounded border-[var(--esc-border)] text-[var(--esc-primary)] focus:ring-[var(--esc-primary)]"
            />
            I understand this cannot be undone
          </label>
          <label className="flex items-center gap-3 text-sm text-[var(--esc-muted)] cursor-pointer hover:text-[var(--esc-ink)] transition-colors">
            <input
              type="checkbox"
              checked={skipConfirm}
              onChange={(e) => setSkipConfirm(e.target.checked)}
              className="h-4 w-4 rounded border-[var(--esc-border)] text-[var(--esc-primary)] focus:ring-[var(--esc-primary)]"
            />
            Don't show this confirmation again
          </label>
        </div>

        <div className="mt-6 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[var(--esc-muted)] hover:text-[var(--esc-ink)] rounded-xl h-11 px-4">
            Cancel
          </Button>
          <Button
            variant="destructive"
            onClick={onConfirm}
            disabled={!confirmed}
            className="bg-[var(--esc-error)] text-white hover:bg-[var(--esc-error)]/90 rounded-xl h-11 px-6 active:scale-[0.96] transition-transform font-medium"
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
    <div className="fixed inset-0 z-[130] flex items-center justify-center bg-[var(--esc-ink)]/40 p-4" onClick={onCancel}>
      <div className="w-full max-w-md rounded-[24px] border border-[var(--esc-border)] bg-[var(--esc-surface)] p-6 shadow-xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-2xl bg-[var(--esc-secondary)]">
          {action === 'move' ? <Move className="h-6 w-6 text-[var(--esc-primary)]" /> : <Trash2 className="h-6 w-6 text-[var(--esc-error)]" />}
        </div>
        <h2 className="text-xl font-bold text-[var(--esc-ink)]" style={{ fontFamily: 'var(--font-display)' }}>
          {action === 'move' ? "Move Items" : "Delete Selected Items"}
        </h2>
        <p className="mt-2 text-sm text-[var(--esc-muted)]">
          {action === 'move'
            ? `Move ${items.length} selected item(s) to a new location.`
            : `Permanently delete ${items.length} selected item(s).`}
        </p>

        {action === 'move' && (
          <div className="mt-6 space-y-2">
            <label className="text-xs font-semibold text-[var(--esc-muted)] uppercase tracking-wider">Destination Path</label>
            <Input
              placeholder="e.g. Documents/Work"
              value={dest}
              onChange={(e) => setDest(e.target.value)}
              className="bg-[var(--esc-canvas)] border-[var(--esc-border)] text-[var(--esc-ink)] rounded-xl h-12 text-base px-4"
            />
          </div>
        )}

        <div className="mt-8 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[var(--esc-muted)] hover:text-[var(--esc-ink)] rounded-xl h-11 px-4">
            Cancel
          </Button>
          <Button
            variant={action === 'move' ? 'default' : 'destructive'}
            onClick={() => onConfirm(dest)}
            disabled={action === 'move' && !dest}
            className={action === 'move'
              ? "bg-[var(--esc-primary)] text-white hover:bg-[var(--esc-primary)]/90 rounded-xl h-11 px-6 active:scale-[0.96] transition-transform font-medium"
              : "bg-[var(--esc-error)] text-white hover:bg-[var(--esc-error)]/90 rounded-xl h-11 px-6 active:scale-[0.96] transition-transform font-medium"
            }
          >
            {action === 'move' ? "Move Items" : "Delete All"}
          </Button>
        </div>
      </div>
    </div>
  );
}
