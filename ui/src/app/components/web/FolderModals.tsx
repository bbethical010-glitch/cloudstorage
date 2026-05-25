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
      <div className="w-full max-w-md rounded-lg border border-[#1F2937] bg-[#111827] p-6 shadow-2xl" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-blue-500/10">
            <Folder className="h-5 w-5 text-blue-500" />
          </div>
          <h2 className="text-lg font-bold text-white">Create New Folder</h2>
        </div>
        
        <div className="space-y-4">
          <div>
            <label className="text-xs font-medium text-[#9CA3AF] mb-1 block">Folder Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              placeholder="e.g. Documents, Photos"
              className="bg-[#0B1220] border-[#374151] text-white"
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
            <Button variant="ghost" onClick={onClose} className="text-[#9CA3AF] hover:text-white">Cancel</Button>
            <Button 
              onClick={() => {
                if (name.trim()) {
                  onCreate(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim()}
              className="bg-blue-600 hover:bg-blue-700 text-white"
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
      <div className="w-full max-w-md rounded-lg border border-[#1F2937] bg-[#111827] p-6 shadow-2xl" onClick={e => e.stopPropagation()}>
        <div className="flex items-center gap-3 mb-6">
          <div className="flex h-10 w-10 items-center justify-center rounded-lg bg-emerald-500/10">
            <FileEdit className="h-5 w-5 text-emerald-500" />
          </div>
          <h2 className="text-lg font-bold text-white">Rename Item</h2>
        </div>
        
        <div className="space-y-4">
          <div>
            <label className="text-xs font-medium text-[#9CA3AF] mb-1 block">New Name</label>
            <Input
              value={name}
              onChange={(e) => setName(e.target.value)}
              className="bg-[#0B1220] border-[#374151] text-white"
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
            <Button variant="ghost" onClick={onClose} className="text-[#9CA3AF] hover:text-white">Cancel</Button>
            <Button 
              onClick={() => {
                if (name.trim() && name.trim() !== initialName) {
                  onRename(name.trim());
                  onClose();
                }
              }}
              disabled={!name.trim() || name.trim() === initialName}
              className="bg-emerald-600 hover:bg-emerald-700 text-white"
            >
              Save Changes
            </Button>
          </div>
        </div>
      </div>
    </div>
  );
}
