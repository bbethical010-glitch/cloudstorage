import React, { useState } from 'react';

interface ConnectScreenV2Props {
  onConnect: (code: string, password?: string) => Promise<void> | void;
  defaultConnectCode?: string;
}

export const ConnectScreenV2: React.FC<ConnectScreenV2Props> = ({
  onConnect,
  defaultConnectCode = '842910',
}) => {
  const [code, setCode] = useState(defaultConnectCode);
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);
  const [isConnecting, setIsConnecting] = useState(false);
  const [error, setError] = useState<string | null>(null);

  const handleSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!code.trim()) {
      setError('Please enter your 6-digit code or node code');
      return;
    }
    setError(null);
    setIsConnecting(true);
    try {
      await onConnect(code.trim(), password || undefined);
    } catch (err: any) {
      setError(err?.message || 'Failed to establish direct connection with node.');
    } finally {
      setIsConnecting(false);
    }
  };

  return (
    <div className="min-h-screen bg-background flex flex-col items-center justify-center p-4 sm:p-6 select-none">
      <div className="w-full max-w-md bg-surface-bright border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col overflow-hidden animate-in fade-in duration-300">
        {/* Brand Banner */}
        <div className="bg-primary text-on-primary p-6 border-b-2 border-primary flex flex-col items-center text-center gap-2">
          <div className="w-12 h-12 bg-secondary border-2 border-primary flex items-center justify-center shadow-[3px_3px_0px_#ffcc00] mb-1">
            <span className="material-symbols-outlined text-surface text-2xl animate-flame">
              local_fire_department
            </span>
          </div>
          <h1 className="font-headline font-black text-2xl uppercase tracking-tight text-on-primary">
            ENABLIT CONSOLE
          </h1>
          <p className="font-body text-xs text-inverse-on-surface opacity-90 max-w-xs">
            Connect directly to your phone's storage. No cloud servers, 100% private.
          </p>
        </div>

        {/* Connect Form */}
        <form onSubmit={handleSubmit} className="p-6 flex flex-col gap-5">
          {error && (
            <div className="p-3 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] flex items-center gap-2">
              <span className="material-symbols-outlined text-[18px]">error</span>
              <span>{error}</span>
            </div>
          )}

          {/* Connect Code Input */}
          <div className="flex flex-col gap-1.5">
            <label className="font-headline font-extrabold text-xs uppercase tracking-wider text-on-surface flex items-center justify-between">
              <span>6-Digit Node Code</span>
              <span className="text-[10px] text-on-surface-variant font-body">From phone app</span>
            </label>
            <div className="relative">
              <input
                autoFocus
                value={code}
                onChange={(e) => setCode(e.target.value.toUpperCase())}
                placeholder="e.g. 842910 or ESC-2026"
                className="w-full bg-surface border-2 border-primary py-2.5 px-3.5 font-headline font-bold text-base text-on-surface uppercase tracking-wider placeholder:text-on-surface-variant/50 focus:outline-none shadow-[3px_3px_0px_#1a1a1a]"
                type="text"
              />
              <span className="material-symbols-outlined absolute right-3 top-3 text-on-surface-variant text-[20px]">
                dialpad
              </span>
            </div>
          </div>

          {/* Optional Password */}
          <div className="flex flex-col gap-1.5">
            <div className="flex items-center justify-between">
              <label className="font-headline font-extrabold text-xs uppercase tracking-wider text-on-surface">
                Node Password
              </label>
              <button
                type="button"
                onClick={() => setShowPassword(!showPassword)}
                className="text-[10px] font-headline font-bold uppercase text-on-surface-variant hover:text-primary"
              >
                {showPassword ? 'Hide' : 'Show'}
              </button>
            </div>
            <div className="relative">
              <input
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                placeholder="Leave blank if not set"
                className="w-full bg-surface border-2 border-primary py-2.5 px-3.5 font-body text-sm text-on-surface placeholder:text-on-surface-variant/50 focus:outline-none shadow-[3px_3px_0px_#1a1a1a]"
                type={showPassword ? 'text' : 'password'}
              />
              <span className="material-symbols-outlined absolute right-3 top-3 text-on-surface-variant text-[20px]">
                lock
              </span>
            </div>
          </div>

          {/* Connect Button */}
          <button
            type="submit"
            disabled={isConnecting}
            className="w-full mt-2 py-3 bg-primary-container text-on-primary-container border-2 border-primary font-headline font-black text-sm uppercase tracking-wider shadow-[4px_4px_0px_#1a1a1a] hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 disabled:opacity-50 flex items-center justify-center gap-2"
          >
            <span className="material-symbols-outlined text-[20px]">
              {isConnecting ? 'sync' : 'bolt'}
            </span>
            <span>{isConnecting ? 'Connecting to Phone...' : 'Connect to Phone'}</span>
          </button>

          {/* Direct WiFi Hint */}
          <div className="p-3 bg-surface-container border border-primary flex items-start gap-2.5 text-[11px] font-body text-on-surface-variant">
            <span className="material-symbols-outlined text-primary text-[16px] shrink-0 mt-0.5">wifi</span>
            <span>For maximum speed (up to 400 MB/s), ensure your computer and phone are connected to the same Wi-Fi.</span>
          </div>
        </form>
      </div>
    </div>
  );
};
