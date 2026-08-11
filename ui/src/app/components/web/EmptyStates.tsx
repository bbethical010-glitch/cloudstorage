import { FolderOpen, SearchX } from "lucide-react";
import { EmptyState } from "../ui/empty-state";
import { Button } from "../ui/button";
import { usePermissions } from "../../hooks/usePermissions";

export function EmptyFolderState({ onUpload }: { onUpload?: () => void }) {
  const { canUpload } = usePermissions();
  return (
    <div className="flex w-full h-full min-h-[300px] items-center justify-center">
      <EmptyState
        icon={<FolderOpen className="w-8 h-8 text-[var(--color-pencil-gray)]" />}
        title="This folder is empty"
        description={
          canUpload
            ? "Get started by uploading files or creating a new folder here."
            : "There are no files in this directory yet."
        }
        action={
          canUpload && onUpload ? (
            <Button
              variant="default"
              onClick={onUpload}
              className="shadow-lg shadow-[var(--color-sky-crayon)]/20"
            >
              Upload Files
            </Button>
          ) : undefined
        }
      />
    </div>
  );
}

export function EmptySearchState({ query }: { query: string }) {
  return (
    <div className="flex w-full h-full min-h-[300px] items-center justify-center">
      <EmptyState
        icon={<SearchX className="w-8 h-8 text-[var(--color-pencil-gray)]" />}
        title="No results found"
        description={`We couldn't find any files matching "${query}". Try checking for typos or using different keywords.`}
      />
    </div>
  );
}
