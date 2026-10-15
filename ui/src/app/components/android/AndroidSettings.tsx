import React from "react";

export function AndroidSettings() {
  return (
    <div className="p-6 max-w-4xl mx-auto space-y-6">
      <div className="space-y-2">
        <div className="h-7 w-36 bg-white/10 rounded-lg animate-pulse" />
        <div className="h-4 w-64 bg-white/5 rounded-md animate-pulse" />
      </div>

      <div className="space-y-4">
        {[1, 2, 3].map((group) => (
          <div key={group} className="p-5 rounded-2xl bg-white/[0.03] border border-white/10 space-y-4">
            <div className="h-5 w-28 bg-white/10 rounded animate-pulse" />
            <div className="space-y-3">
              {[1, 2, 3].map((item) => (
                <div key={item} className="flex items-center justify-between py-2 border-b border-white/5 last:border-0">
                  <div className="flex items-center gap-3">
                    <div className="h-8 w-8 bg-white/10 rounded-lg animate-pulse" />
                    <div className="space-y-1">
                      <div className="h-4 w-32 bg-white/10 rounded animate-pulse" />
                      <div className="h-3 w-48 bg-white/5 rounded animate-pulse" />
                    </div>
                  </div>
                  <div className="h-6 w-12 bg-white/10 rounded-full animate-pulse" />
                </div>
              ))}
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}
