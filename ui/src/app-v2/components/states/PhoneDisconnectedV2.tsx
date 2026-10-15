import React, { useState, useEffect } from 'react';

interface PhoneDisconnectedV2Props {
  onRetry: () => void;
  onOpenDiagnostics?: () => void;
}

export const PhoneDisconnectedV2: React.FC<PhoneDisconnectedV2Props> = ({
  onRetry,
  onOpenDiagnostics,
}) => {
  const [countdown, setCountdown] = useState(12);
  const [isRetrying, setIsRetrying] = useState(false);

  useEffect(() => {
    if (countdown <= 0) {
      handleRetry();
      return;
    }
    const timer = setInterval(() => {
      setCountdown((c) => c - 1);
    }, 1000);
    return () => clearInterval(timer);
  }, [countdown]);

  const handleRetry = () => {
    setIsRetrying(true);
    setCountdown(12);
    onRetry();
    setTimeout(() => setIsRetrying(false), 2000);
  };

  return (
    <div className="w-full flex-1 flex flex-col items-center justify-center p-4 sm:p-6 lg:p-8 bg-background">
      {/* Top Auto-Retry Status Pill */}
      <div className="mb-6 inline-flex items-center gap-3 bg-surface border-2 border-primary px-4 py-2 shadow-[4px_4px_0px_#1a1a1a]">
        <span className="relative flex h-3 w-3">
          <span className="animate-ping absolute inline-flex h-full w-full rounded-full bg-secondary opacity-75" />
          <span className="relative inline-flex rounded-full h-3 w-3 bg-secondary" />
        </span>
        <span className="font-headline text-xs font-bold tracking-wider uppercase text-on-surface">
          Phone Disconnected • Retrying in{' '}
          <span className="text-secondary font-extrabold text-sm">{countdown}s</span>...
        </span>
        <svg className={`w-4 h-4 text-primary ${isRetrying ? 'animate-spin' : ''}`} fill="none" viewBox="0 0 24 24">
          <circle className="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" strokeWidth="4" />
          <path className="opacity-75" d="M4 12a8 8 0 018-8v4a4 4 0 00-4 4H4z" fill="currentColor" />
        </svg>
      </div>

      {/* Centered Brutalist Error Recovery Hero Card */}
      <div className="w-full max-w-2xl bg-surface-bright border-[3px] border-primary shadow-[6px_6px_0px_#1a1a1a] flex flex-col">
        {/* Bold Alert Banner Header */}
        <div className="bg-secondary text-surface border-b-[3px] border-primary px-5 py-3 flex items-center justify-between">
          <div className="flex items-center gap-2">
            <span className="material-symbols-outlined text-[20px]">power_off</span>
            <span className="font-headline font-extrabold text-xs sm:text-sm uppercase tracking-widest text-surface">
              PAUSED // DRIVE UNPLUGGED
            </span>
          </div>
          <span className="font-headline text-[10px] font-bold uppercase px-2 py-0.5 bg-surface text-on-surface border border-primary">
            Offline Mode
          </span>
        </div>

        {/* Card Body */}
        <div className="p-6 sm:p-8 space-y-6">
          <div className="flex flex-col sm:flex-row items-center sm:items-start gap-6 pb-6 border-b-2 border-surface-container-high">
            {/* Stylized Neo-brutalist Extinguished Bonfire Illustration */}
            <div className="shrink-0 w-28 h-28 bg-surface-container border-2 border-primary relative flex items-center justify-center shadow-[3px_3px_0px_#1a1a1a]">
              <div className="absolute -top-1.5 -left-1.5 w-3 h-3 bg-primary" />
              <div className="absolute -bottom-1.5 -right-1.5 w-3 h-3 bg-secondary" />
              <svg className="w-20 h-20" fill="none" viewBox="0 0 100 100">
                <rect fill="#1a1a1a" height="10" stroke="#1a1a1a" strokeWidth="2" transform="rotate(-18 22 70)" width="48" x="22" y="70" />
                <rect fill="#4a4a4a" height="10" stroke="#1a1a1a" strokeWidth="2" transform="rotate(22 35 55)" width="48" x="35" y="55" />
                <circle cx="28" cy="74" fill="#ffcc00" r="3" />
                <circle cx="72" cy="72" fill="#ffcc00" r="3" />
                <path d="M46 52 C 40 40, 56 34, 48 22 C 44 16, 52 10, 48 6" stroke="#4a4a4a" strokeDasharray="3 3" strokeLinecap="round" strokeWidth="2.5" />
                <path d="M58 54 C 64 42, 54 36, 62 24 C 66 18, 60 12, 64 8" stroke="#d0cbc3" strokeDasharray="2 2" strokeLinecap="round" strokeWidth="2" />
                <line stroke="#1a1a1a" strokeDasharray="4 2" strokeWidth="3" x1="12" x2="28" y1="28" y2="28" />
                <rect fill="#e63b2e" height="8" stroke="#1a1a1a" strokeWidth="1.5" width="8" x="28" y="24" />
                <path d="M38 28 L42 28" stroke="#1a1a1a" strokeWidth="2" />
              </svg>
            </div>

            {/* Plain-English Human Headline & Explanation */}
            <div className="text-center sm:text-left space-y-2">
              <h1 className="font-headline font-extrabold text-2xl sm:text-3xl text-on-surface leading-tight tracking-tight uppercase">
                Where did your phone go?
              </h1>
              <p className="font-body text-sm text-on-surface-variant leading-relaxed">
                We lost connection to your Android phone. Make sure your phone screen is unlocked, your Wi-Fi is connected, or check that your USB drive is plugged into your phone.
              </p>
            </div>
          </div>

          {/* 3-Step Simple User Checklist */}
          <div className="space-y-3">
            <span className="font-headline text-xs font-bold uppercase tracking-wider text-on-surface flex items-center gap-1.5">
              <span className="material-symbols-outlined text-base text-secondary">checklist</span>
              Quick Checklist to Reconnect:
            </span>
            <div className="grid grid-cols-1 gap-2.5">
              <div className="flex items-center gap-3 p-3 bg-surface-container-low border border-primary">
                <span className="w-6 h-6 bg-primary text-on-primary font-headline font-bold text-xs flex items-center justify-center shrink-0">1</span>
                <span className="text-xs font-body text-on-surface"><strong>Unlock your phone screen:</strong> Keep Enablit active in the foreground.</span>
              </div>
              <div className="flex items-center gap-3 p-3 bg-surface-container-low border border-primary">
                <span className="w-6 h-6 bg-primary text-on-primary font-headline font-bold text-xs flex items-center justify-center shrink-0">2</span>
                <span className="text-xs font-body text-on-surface"><strong>Check same Wi-Fi network:</strong> Direct peer channel works best on local Wi-Fi.</span>
              </div>
              <div className="flex items-center gap-3 p-3 bg-surface-container-low border border-primary">
                <span className="w-6 h-6 bg-primary text-on-primary font-headline font-bold text-xs flex items-center justify-center shrink-0">3</span>
                <span className="text-xs font-body text-on-surface"><strong>Verify USB storage:</strong> If browsing external drives, ensure the cable is firmly attached.</span>
              </div>
            </div>
          </div>

          {/* Action Buttons */}
          <div className="flex flex-col sm:flex-row items-center justify-end gap-3 pt-4 border-t-2 border-surface-container-high">
            {onOpenDiagnostics && (
              <button
                onClick={onOpenDiagnostics}
                className="w-full sm:w-auto px-4 py-2.5 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[3px_3px_0px_#1a1a1a]"
              >
                Diagnostics
              </button>
            )}
            <button
              onClick={handleRetry}
              disabled={isRetrying}
              className="w-full sm:w-auto flex items-center justify-center gap-2 px-5 py-2.5 bg-primary-container text-on-primary-container border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#1a1a1a]"
            >
              <span className="material-symbols-outlined text-[18px]">refresh</span>
              <span>{isRetrying ? 'Reconnecting...' : 'Try Reconnecting Now'}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
