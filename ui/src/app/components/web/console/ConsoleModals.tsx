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
      <div className="w-full max-w-md rounded-lg border border-[#3A1F2A] bg-[#111827] p-6 shadow-2xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-[#EF4444]/10">
          <AlertCircle className="h-6 w-6 text-[#EF4444]" />
        </div>
        <h2 className="text-xl font-bold text-white">
          {file.isDirectory ? "Delete folder and all contents?" : "Delete this file?"}
        </h2>
        <p className="mt-3 break-all rounded-lg border border-[#1F2937] bg-[#0B1220] px-3 py-2 text-sm text-[#E5E7EB]">
          {file.name}
        </p>
        {file.isDirectory && (
          <p className="mt-4 text-sm leading-relaxed text-[#FCA5A5]">
            This will permanently delete the folder and everything inside it. This action cannot be undone.
          </p>
        )}
        <div className="mt-5 space-y-3">
          <label className="flex items-center gap-3 text-sm text-[#CBD5E1] cursor-pointer">
            <input
              type="checkbox"
              checked={confirmed}
              onChange={(e) => setConfirmed(e.target.checked)}
              className="h-4 w-4 rounded border-[#374151] bg-[#0B1220]"
            />
            I understand this cannot be undone
          </label>
          <label className="flex items-center gap-3 text-sm text-[#9CA3B8] cursor-pointer opacity-70 hover:opacity-100 transition-opacity">
            <input
              type="checkbox"
              checked={skipConfirm}
              onChange={(e) => setSkipConfirm(e.target.checked)}
              className="h-4 w-4 rounded border-[#374151] bg-[#0B1220]"
            />
            Don't show this confirmation again
          </label>
        </div>

        <div className="mt-6 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[#CBD5E1] hover:text-white">
            Cancel
          </Button>
          <Button
            onClick={onConfirm}
            disabled={!confirmed}
            className="rounded-lg bg-[#DC2626] text-white hover:bg-[#B91C1C] disabled:cursor-not-allowed disabled:opacity-50"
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
      <div className="w-full max-w-md rounded-lg border border-[#3A1F2A] bg-[#111827] p-6 shadow-2xl" onClick={(e) => e.stopPropagation()}>
        <div className="mb-4 flex h-12 w-12 items-center justify-center rounded-lg bg-blue-500/10">
          {action === 'move' ? <Move className="h-6 w-6 text-blue-500" /> : <Trash2 className="h-6 w-6 text-red-500" />}
        </div>
        <h2 className="text-xl font-bold text-white">
          {action === 'move' ? "Move Items" : "Bulk Delete"}
        </h2>
        <p className="mt-2 text-sm text-[#9CA3B8]">
          {action === 'move'
            ? `Move ${items.length} selected item(s) to a new location.`
            : `Permanently delete ${items.length} selected item(s).`}
        </p>

        {action === 'move' && (
          <div className="mt-6 space-y-2">
            <label className="text-xs font-medium text-[#7A8099] uppercase tracking-wider">Destination Path</label>
            <Input
              placeholder="e.g. Documents/Work"
              value={dest}
              onChange={(e) => setDest(e.target.value)}
              className="bg-[#0B1220] border-[#1F2937] text-white"
            />
          </div>
        )}

        <div className="mt-8 flex justify-end gap-3">
          <Button variant="ghost" onClick={onCancel} className="text-[#CBD5E1] hover:text-white">
            Cancel
          </Button>
          <Button
            onClick={() => onConfirm(dest)}
            disabled={action === 'move' && !dest}
            className={`rounded-lg text-white ${action === 'move' ? "bg-blue-600 hover:bg-blue-700" : "bg-red-600 hover:bg-red-700"}`}
          >
            {action === 'move' ? "Move Items" : "Delete All"}
          </Button>
        </div>
      </div>
    </div>
  );
}
