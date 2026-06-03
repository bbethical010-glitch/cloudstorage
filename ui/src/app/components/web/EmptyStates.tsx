import { FolderOpen, SearchX } from "lucide-react";
import { EmptyState } from "../ui/empty-state";
import { Button } from "../ui/button";

export function EmptyFolderState({ onUpload }: { onUpload?: () => void }) {
  return (
    <div className="flex w-full h-full min-h-[300px] items-center justify-center">
      <EmptyState
        icon={<FolderOpen className="w-8 h-8 text-muted-foreground" />}
        title="This folder is empty"
        description="Get started by uploading files or creating a new folder here."
        action={
          onUpload ? (
            <Button
              onClick={onUpload}
              className="bg-primary hover:bg-primary/90 text-primary-foreground shadow-lg shadow-primary/20"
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
        icon={<SearchX className="w-8 h-8 text-muted-foreground" />}
        title="No results found"
        description={`We couldn't find any files matching "${query}". Try checking for typos or using different keywords.`}
      />
    </div>
  );
}
