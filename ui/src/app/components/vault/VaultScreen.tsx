import React from 'react';
import { Card } from '../ui/card';

export function VaultScreen() {
  return (
    <div className="flex flex-col items-center justify-center min-h-screen bg-[var(--surface-frost-white)] p-4 text-[#E5E7EB]">
      <Card className="w-full max-w-md p-8 bg-[var(--surface-frost-white)]/90 backdrop-blur-xl border-amber-900/50 shadow-2xl rounded-3xl">
        <h2 className="text-2xl font-bold text-center text-amber-400 mb-4">Secure Vault unavailable</h2>
        <p className="text-sm text-slate-200 text-center mb-6 leading-relaxed">
          The encrypted-vault format, key lifecycle and recovery contract are not available in this release.
          No vault unlock, protected-file upload or successful encrypted state is claimed.
        </p>
        <div className="rounded-xl border border-amber-700/50 bg-amber-950/30 p-4 text-center text-sm text-amber-200">
          Locked — implementation pending S14.
        </div>
      </Card>
    </div>
  );
}
