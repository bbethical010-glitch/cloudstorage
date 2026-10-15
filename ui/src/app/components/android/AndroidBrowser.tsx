import React from "react";

export function formatSize(bytes: number) {
  if (bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ["B", "KB", "MB", "GB", "TB"];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + " " + sizes[i];
}

export function formatDate(timestamp: number) {
  if (!timestamp) return "Unknown";
  return new Date(timestamp).toLocaleDateString();
}

export function AndroidBrowser({ initialPath = "" }: { initialPath?: string } = {}) {
  return (
    <div className="p-6 max-w-4xl mx-auto space-y-6">
      <div className="flex items-center justify-between">
        <div className="space-y-2">
          <div className="h-7 w-40 bg-white/10 rounded-lg animate-pulse" />
          <div className="h-4 w-60 bg-white/5 rounded-md animate-pulse" />
        </div>
        <div className="flex gap-2">
          <div className="h-9 w-24 bg-white/10 rounded-xl animate-pulse" />
          <div className="h-9 w-24 bg-white/10 rounded-xl animate-pulse" />
        </div>
      </div>

      <div className="h-11 w-full bg-white/[0.04] rounded-xl border border-white/10 animate-pulse" />

      <div className="space-y-3">
        {[1, 2, 3, 4, 5, 6].map((i) => (
          <div
            key={i}
            className="flex items-center justify-between p-4 rounded-xl bg-white/[0.02] border border-white/5"
          >
            <div className="flex items-center gap-3">
              <div className="h-10 w-10 bg-white/10 rounded-lg animate-pulse" />
              <div className="space-y-1.5">
                <div className="h-4 w-44 bg-white/10 rounded animate-pulse" />
                <div className="h-3 w-28 bg-white/5 rounded animate-pulse" />
              </div>
            </div>
            <div className="h-4 w-16 bg-white/5 rounded animate-pulse" />
          </div>
        ))}
      </div>
    </div>
  );
}
