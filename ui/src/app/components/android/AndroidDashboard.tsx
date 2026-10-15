import React from "react";

export function AndroidDashboard() {
  return (
    <div className="p-6 max-w-4xl mx-auto space-y-6">
      <div className="flex items-center justify-between">
        <div className="space-y-2">
          <div className="h-7 w-48 bg-white/10 rounded-lg animate-pulse" />
          <div className="h-4 w-72 bg-white/5 rounded-md animate-pulse" />
        </div>
        <div className="h-8 w-24 bg-white/10 rounded-full animate-pulse" />
      </div>

      <div className="p-6 rounded-2xl bg-white/[0.03] border border-white/10 space-y-4">
        <div className="h-6 w-36 bg-white/10 rounded animate-pulse" />
        <div className="h-20 w-full bg-white/5 rounded-xl animate-pulse" />
        <div className="flex gap-3">
          <div className="h-10 w-32 bg-white/10 rounded-xl animate-pulse" />
          <div className="h-10 w-32 bg-white/10 rounded-xl animate-pulse" />
        </div>
      </div>

      <div className="grid grid-cols-1 md:grid-cols-3 gap-4">
        {[1, 2, 3].map((i) => (
          <div key={i} className="p-5 rounded-2xl bg-white/[0.03] border border-white/10 space-y-3">
            <div className="h-4 w-20 bg-white/10 rounded animate-pulse" />
            <div className="h-8 w-28 bg-white/15 rounded animate-pulse" />
            <div className="h-3 w-full bg-white/5 rounded animate-pulse" />
          </div>
        ))}
      </div>

      <div className="p-6 rounded-2xl bg-white/[0.03] border border-white/10 space-y-4">
        <div className="h-5 w-32 bg-white/10 rounded animate-pulse" />
        <div className="space-y-2">
          {[1, 2, 3].map((i) => (
            <div key={i} className="h-12 w-full bg-white/5 rounded-xl animate-pulse" />
          ))}
        </div>
      </div>
    </div>
  );
}
