import { FolderOpen, SearchX } from "lucide-react";

export function EmptyFolderState({ onUpload }: { onUpload?: () => void }) {
  return (
    <div className="flex flex-col items-center justify-center w-full h-full min-h-[300px] text-center px-4">
      <div className="w-20 h-20 bg-[#1F2937]/50 rounded-full flex items-center justify-center mb-6">
        <FolderOpen className="w-10 h-10 text-[#4B5563]" />
      </div>
      <h3 className="text-xl font-bold text-white mb-2">This folder is empty</h3>
      <p className="text-[#9CA3AF] text-sm max-w-[250px] mb-6">
        Get started by uploading files or creating a new folder here.
      </p>
      {onUpload && (
        <button
          onClick={onUpload}
          className="px-6 py-2.5 bg-[#2563EB] hover:bg-[#1D4ED8] text-white text-sm font-semibold rounded-lg transition-colors shadow-lg shadow-blue-500/20"
        >
          Upload Files
        </button>
      )}
    </div>
  );
}

export function EmptySearchState({ query }: { query: string }) {
  return (
    <div className="flex flex-col items-center justify-center w-full h-full min-h-[300px] text-center px-4">
      <div className="w-20 h-20 bg-[#1F2937]/50 rounded-full flex items-center justify-center mb-6">
        <SearchX className="w-10 h-10 text-[#4B5563]" />
      </div>
      <h3 className="text-xl font-bold text-white mb-2">No results found</h3>
      <p className="text-[#9CA3AF] text-sm max-w-[250px]">
        We couldn't find any files matching "{query}". Try checking for typos or using different keywords.
      </p>
    </div>
  );
}
