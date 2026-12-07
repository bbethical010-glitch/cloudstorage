import React, { useState, useRef, useEffect } from 'react';

export interface ConnectScreenV2Props {
  onConnect: (code: string, password?: string) => Promise<void> | void;
  defaultConnectCode?: string;
  phoneName?: string;
  storageInfo?: string;
}

interface AppIconProps {
  name: string;
  className?: string;
}

const AppIcon: React.FC<AppIconProps> = ({ name, className = 'w-5 h-5' }) => {
  switch (name) {
    case 'smartphone':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M17 1.01L7 1c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-1.99-2-1.99zM17 19H7V5h10v14zm-5-1c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1z" />
        </svg>
      );
    case 'phonelink_ring':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M20.1 7.7l-1 1c1.8 1.8 1.8 4.6 0 6.5l1 1c2.3-2.3 2.3-6.1 0-8.5zM18 9.8l-1 1c.7.7.7 1.8 0 2.5l1 1c1.2-1.2 1.2-3.2 0-4.5zM14 1H4c-1.1 0-2 .9-2 2v18c0 1.1.9 2 2 2h10c1.1 0 2-.9 2-2V3c0-1.1-.9-2-2-2zm0 18H4V5h10v14zm-5-1c.55 0 1-.45 1-1s-.45-1-1-1-1 .45-1 1 .45 1 1 1z" />
        </svg>
      );
    case 'pin':
    case 'dialpad':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 19c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zM6 1c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0 6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm12-8c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm-6 8c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm6 2c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm-6-4c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2zm0-6c-1.1 0-2 .9-2 2s.9 2 2 2 2-.9 2-2-.9-2-2-2z" />
        </svg>
      );
    case 'key':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12.65 10C11.83 7.67 9.61 6 7 6c-3.31 0-6 2.69-6 6s2.69 6 6 6c2.61 0 4.83-1.67 5.65-4H17v4h4v-4h2v-4H12.65zM7 14c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2z" />
        </svg>
      );
    case 'verified_user':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm-2 16l-4-4 1.41-1.41L10 14.17l6.59-6.59L18 9l-8 8z" />
        </svg>
      );
    case 'encrypted':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z" />
        </svg>
      );
    case 'arrow_forward':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 4l-1.41 1.41L16.17 11H4v2h12.17l-5.58 5.59L12 20l8-8z" />
        </svg>
      );
    case 'qr_code_scanner':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M9.5 6.5v3h-3v-3h3M11 5H5v6h6V5zm-1.5 9.5v3h-3v-3h3M11 13H5v6h6v-6zm9.5-6.5v3h-3v-3h3M21 5h-6v6h6V5zm-6 8h1.5v1.5H15V13zm1.5 1.5H18V16h-1.5v-1.5zm1.5-1.5H19.5v1.5H18V13zm-3 3h1.5v1.5H15V16zm1.5 1.5H18V19h-1.5v-1.5zm1.5-1.5H19.5v1.5H18V16zm1.5 1.5H21V19h-1.5v-1.5zM7 2H2v5h2V4h3V2zm15 0h-5v2h3v3h2V2zM7 22H4v-3H2v5h5v-2zm13-3v3h-3v2h5v-5h-2z" />
        </svg>
      );
    case 'visibility':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 4.5C7 4.5 2.73 7.61 1 12c1.73 4.39 6 7.5 11 7.5s9.27-3.11 11-7.5c-1.73-4.39-6-7.5-11-7.5zM12 17c-2.76 0-5-2.24-5-5s2.24-5 5-5 5 2.24 5 5-2.24 5-5 5zm0-8c-1.66 0-3 1.34-3 3s1.34 3 3 3 3-1.34 3-3-1.34-3-3-3z" />
        </svg>
      );
    case 'visibility_off':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 7c2.76 0 5 2.24 5 5 0 .65-.13 1.26-.36 1.83l2.92 2.92c1.51-1.26 2.7-2.89 3.44-4.75-1.73-4.39-6-7.5-11-7.5-1.4 0-2.74.25-3.98.7l2.16 2.16C10.74 7.13 11.35 7 12 7zM2 4.27l2.28 2.28.46.46C3.08 8.3 1.78 10.02 1 12c1.73 4.39 6 7.5 11 7.5 1.55 0 3.03-.3 4.38-.84l.42.42L19.73 22 21 20.73 3.27 3 2 4.27zM7.53 9.8l1.55 1.55c-.05.21-.08.43-.08.65 0 1.66 1.34 3 3 3 .22 0 .44-.03.65-.08l1.55 1.55c-.67.33-1.41.53-2.2.53-2.76 0-5-2.24-5-5 0-.79.2-1.53.53-2.2zm4.31-.78l3.15 3.15.02-.16c0-1.66-1.34-3-3-3l-.17.01z" />
        </svg>
      );
    case 'lock':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M18 8h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm-6 9c-1.1 0-2-.9-2-2s.9-2 2-2 2 .9 2 2-.9 2-2 2zm3.1-9H8.9V6c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2z" />
        </svg>
      );
    case 'lock_open':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 17c1.1 0 2-.9 2-2s-.9-2-2-2-2 .9-2 2 .9 2 2 2zm6-9h-1V6c0-2.76-2.24-5-5-5S7 3.24 7 6h1.9c0-1.71 1.39-3.1 3.1-3.1 1.71 0 3.1 1.39 3.1 3.1v2H6c-1.1 0-2 .9-2 2v10c0 1.1.9 2 2 2h12c1.1 0 2-.9 2-2V10c0-1.1-.9-2-2-2zm0 12H6V10h12v10z" />
        </svg>
      );
    case 'security':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 1L3 5v6c0 5.55 3.84 10.74 9 12 5.16-1.26 9-6.45 9-12V5l-9-4zm0 10.99h7c-.53 4.12-3.28 7.79-7 8.94V12H5V6.3l7-3.11v8.8z" />
        </svg>
      );
    case 'error':
      return (
        <svg className={className} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 2C6.48 2 2 6.48 2 12s4.48 10 10 10 10-4.48 10-10S17.52 2 12 2zm1 15h-2v-2h2v2zm0-4h-2V7h2v6z" />
        </svg>
      );
    case 'sync':
      return (
        <svg className={`${className} animate-spin`} viewBox="0 0 24 24" fill="currentColor">
          <path d="M12 4V1L8 5l4 4V6c3.31 0 6 2.69 6 6 0 1.01-.25 1.97-.7 2.8l1.46 1.46C19.54 15.03 20 13.57 20 12c0-4.42-3.58-8-8-8zm0 14c-3.31 0-6-2.69-6-6 0-1.01.25-1.97.7-2.8L5.24 7.74C4.46 8.97 4 10.43 4 12c0 4.42 3.58 8 8 8v3l4-4-4-4v3z" />
        </svg>
      );
    default:
      return <span className={`material-symbols-outlined ${className}`}>{name}</span>;
  }
};

export const ConnectScreenV2: React.FC<ConnectScreenV2Props> = ({
  onConnect,
  defaultConnectCode,
  phoneName: initialPhoneName,
  storageInfo: initialStorageInfo,
}) => {
  const [activeTab, setActiveTab] = useState<'code' | 'password'>('code');

  // Phone / Node state
  const [phoneName, setPhoneName] = useState<string | undefined>(initialPhoneName);
  const [storageInfo] = useState<string | undefined>(initialStorageInfo);
  const [showSwitchNode, setShowSwitchNode] = useState(false);
  const [customNodeInput, setCustomNodeInput] = useState('');

  // 6-digit PIN state
  const [digits, setDigits] = useState<string[]>(() => {
    const raw = (defaultConnectCode ?? '').replace(/\D/g, '').slice(0, 6);
    const arr = raw.split('');
    while (arr.length < 6) arr.push('');
    return arr;
  });
  const inputRefs = useRef<(HTMLInputElement | null)[]>([]);

  // Password state
  const [password, setPassword] = useState('');
  const [showPassword, setShowPassword] = useState(false);

  // Status & error states
  const [isConnecting, setIsConnecting] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [showQRModal, setShowQRModal] = useState(false);

  // Focus the first empty digit or first digit on mount
  useEffect(() => {
    if (activeTab === 'code') {
      const firstEmptyIndex = digits.findIndex((d) => !d);
      const targetIndex = firstEmptyIndex === -1 ? 0 : firstEmptyIndex;
      inputRefs.current[targetIndex]?.focus();
    }
  }, [activeTab]);

  // Handle digit input change
  const handleDigitChange = (index: number, val: string) => {
    const cleaned = val.replace(/\D/g, '');
    if (!cleaned) {
      setDigits((prev) => {
        const next = [...prev];
        next[index] = '';
        return next;
      });
      return;
    }

    if (cleaned.length > 1) {
      setDigits((prev) => {
        const next = [...prev];
        let writeIdx = index;
        for (let i = 0; i < cleaned.length && writeIdx < 6; i++) {
          next[writeIdx] = cleaned[i];
          writeIdx++;
        }
        return next;
      });
      const nextFocus = Math.min(index + cleaned.length, 5);
      inputRefs.current[nextFocus]?.focus();
      return;
    }

    // Single digit
    const singleDigit = cleaned.slice(-1);
    setDigits((prev) => {
      const next = [...prev];
      next[index] = singleDigit;
      return next;
    });

    if (index < 5) {
      inputRefs.current[index + 1]?.focus();
      inputRefs.current[index + 1]?.select();
    }
  };

  // Handle key down (Backspace and arrow navigation)
  const handleKeyDown = (index: number, e: React.KeyboardEvent<HTMLInputElement>) => {
    if (e.key === 'Backspace') {
      if (!digits[index] && index > 0) {
        e.preventDefault();
        setDigits((prev) => {
          const next = [...prev];
          next[index - 1] = '';
          return next;
        });
        inputRefs.current[index - 1]?.focus();
      } else if (digits[index]) {
        setDigits((prev) => {
          const next = [...prev];
          next[index] = '';
          return next;
        });
      }
    } else if (e.key === 'ArrowLeft' && index > 0) {
      e.preventDefault();
      inputRefs.current[index - 1]?.focus();
      inputRefs.current[index - 1]?.select();
    } else if (e.key === 'ArrowRight' && index < 5) {
      e.preventDefault();
      inputRefs.current[index + 1]?.focus();
      inputRefs.current[index + 1]?.select();
    }
  };

  // Handle paste
  const handlePaste = (e: React.ClipboardEvent<HTMLInputElement>) => {
    e.preventDefault();
    const pasted = e.clipboardData.getData('text').replace(/\D/g, '').slice(0, 6);
    if (!pasted) return;

    setDigits((prev) => {
      const next = [...prev];
      for (let i = 0; i < 6; i++) {
        next[i] = pasted[i] || '';
      }
      return next;
    });

    const targetFocus = Math.min(pasted.length, 5);
    inputRefs.current[targetFocus]?.focus();
  };

  // Submit 6-digit code
  const handleCodeSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    const code = digits.join('');
    if (code.length < 6) {
      setError('Please enter the complete 6-digit code shown on your phone.');
      return;
    }

    setError(null);
    setIsConnecting(true);
    try {
      await onConnect(code);
    } catch (err: any) {
      setError(err?.message || 'Failed to establish direct connection with phone.');
    } finally {
      setIsConnecting(false);
    }
  };

  // Submit password authentication
  const handlePasswordSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!password.trim()) {
      setError('Please enter your node password.');
      return;
    }

    setError(null);
    setIsConnecting(true);
    try {
      const code = digits.join('');
      await onConnect(code, password);
    } catch (err: any) {
      setError(err?.message || 'Authentication failed. Please verify your password.');
    } finally {
      setIsConnecting(false);
    }
  };

  // Handle switch node / custom target
  const handleApplySwitchNode = (e: React.FormEvent) => {
    e.preventDefault();
    if (customNodeInput.trim()) {
      setPhoneName(customNodeInput.trim());
      setShowSwitchNode(false);
      setCustomNodeInput('');
    }
  };

  return (
    <div className="bg-surface font-body text-on-surface min-h-screen flex flex-col justify-center bg-[radial-gradient(#1a1a1a_1px,transparent_1px)] [background-size:24px_24px] antialiased select-none">
      <main className="w-full flex-1 flex items-center justify-center py-8 sm:py-12 px-4 sm:px-6 lg:px-8">
        <div className="w-full max-w-[560px] flex flex-col mx-auto animate-in fade-in duration-300">
          
          {/* System Architecture Breadcrumb & Status */}
          <div className="w-full flex flex-wrap items-center justify-between gap-2.5 mb-3.5">
            <div className="flex items-center space-x-2">
              <div className="w-3.5 h-3.5 bg-primary border-2 border-primary"></div>
              <span className="font-headline font-bold text-xs uppercase tracking-wider text-primary">
                Enablit
              </span>
            </div>
            <div className="flex items-center space-x-2 bg-surface-container-high px-2.5 py-1 border-2 border-primary shadow-[2px_2px_0px_#1a1a1a]">
              <span className="w-2 h-2 rounded-full bg-emerald-500 animate-pulse inline-block"></span>
              <span className="font-headline text-[11px] font-bold uppercase tracking-tight text-primary">
                Ready to connect
              </span>
            </div>
          </div>

          {/* Primary Authentication & Pairing Card */}
          <div className="w-full bg-surface-container-lowest border-2 border-primary shadow-[6px_6px_0px_#1a1a1a] sm:shadow-[8px_8px_0px_#1a1a1a] flex flex-col">
            
            {/* Top Header Banner (Bauhaus Yellow Bar) */}
            <div className="bg-primary-container border-b-2 border-primary p-3.5 sm:p-4 flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center space-x-3 min-w-0">
                <div className="w-9 h-9 bg-surface-container-lowest border-2 border-primary shadow-[2px_2px_0px_#1a1a1a] flex items-center justify-center shrink-0">
                  <AppIcon name="smartphone" className="w-5 h-5 text-primary" />
                </div>
                <div className="min-w-0">
                   <h1 className="font-headline font-bold text-sm sm:text-base leading-none tracking-tight text-primary uppercase truncate">
                     Connect to Phone
                   </h1>
                   <p className="font-body text-[10px] sm:text-[11px] text-primary/80 uppercase font-semibold mt-1">
                     Authenticate before accessing files
                   </p>
                 </div>
               </div>
               <span className="bg-surface-container-lowest text-primary font-headline text-[11px] sm:text-xs font-bold px-2.5 py-1 border-2 border-primary shadow-[2px_2px_0px_#1a1a1a] uppercase tracking-wider shrink-0">
                 Connection pending
               </span>
            </div>

            <div className="p-4 sm:p-6 lg:p-7 flex flex-col gap-5 sm:gap-6">
              
              {/* Optional Error Alert Banner */}
              {error && (
                <div
                  role="alert"
                  className="p-3 bg-error-container text-error border-2 border-error font-headline text-xs font-bold uppercase shadow-[2px_2px_0px_#1a1a1a] flex items-center gap-2"
                >
                  <AppIcon name="error" className="w-4 h-4 text-error shrink-0" />
                  <span>{error}</span>
                </div>
              )}

              {/* Detected Target Node Identity Block */}
              <div className="bg-surface-container-low border-2 border-primary p-3.5 sm:p-4 shadow-[3px_3px_0px_#1a1a1a]">
                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                  <div className="flex items-start space-x-3">
                    <div className="mt-0.5 w-8 h-8 bg-surface-container-lowest border-2 border-primary flex items-center justify-center shrink-0">
                      <AppIcon name="phonelink_ring" className="w-4 h-4 text-primary" />
                    </div>
                    <div className="min-w-0">
                      <div className="flex items-center space-x-2">
                        <span className="font-headline font-bold text-xs sm:text-sm text-primary uppercase tracking-tight">
                           {phoneName || 'Host name unavailable'}
                        </span>
                      </div>
                      <div className="flex items-center space-x-1.5 mt-1">
                         <span className="w-2 h-2 rounded-full bg-outline-variant shrink-0"></span>
                         <span className="font-body text-[10px] sm:text-[11px] font-semibold text-primary truncate">
                           Connection status unavailable
                         </span>
                      </div>
                      <div className="text-[10px] sm:text-[11px] text-on-surface-variant font-medium mt-1 font-body">
                         {storageInfo || 'Storage capacity unavailable'}
                       </div>
                    </div>
                  </div>
                  <button
                    id="switch-node-btn"
                    type="button"
                    onClick={() => setShowSwitchNode(!showSwitchNode)}
                    className="self-start sm:self-auto bg-surface-container-lowest text-[11px] font-headline font-bold text-primary px-2.5 py-1.5 sm:py-1 border-2 border-primary shadow-[2px_2px_0px_#1a1a1a] hover:bg-primary-container active:translate-x-0.5 active:translate-y-0.5 active:shadow-none transition-all uppercase whitespace-nowrap cursor-pointer"
                  >
                    {showSwitchNode ? 'Close' : 'Switch phone'}
                  </button>
                </div>

                {/* Inline switch target dialog */}
                {showSwitchNode && (
                  <form onSubmit={handleApplySwitchNode} className="mt-3 pt-3 border-t-2 border-primary/20 flex flex-col gap-2">
                    <label className="font-headline text-[10px] font-bold uppercase tracking-wider text-on-surface-variant">
                      Custom Device Name or Node ID
                    </label>
                    <div className="flex gap-2">
                      <input
                        type="text"
                        value={customNodeInput}
                        onChange={(e) => setCustomNodeInput(e.target.value)}
                        placeholder="e.g. Galaxy S24 or Pixel 8"
                        className="flex-1 bg-surface-container-lowest border-2 border-primary py-1.5 px-3 font-headline text-xs font-bold text-primary focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
                      />
                      <button
                        type="submit"
                        className="px-3 py-1.5 bg-primary text-on-primary font-headline text-xs font-bold uppercase border-2 border-primary shadow-[2px_2px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-all cursor-pointer"
                      >
                        Set
                      </button>
                    </div>
                  </form>
                )}
              </div>

              {/* Segmented Mode Tabs (Brutalist style) */}
              <div className="grid grid-cols-2 gap-1.5 sm:gap-2 bg-surface-container p-1 border-2 border-primary">
                <button
                  id="tab-code"
                  type="button"
                  onClick={() => {
                    setActiveTab('code');
                    setError(null);
                  }}
                  className={`w-full py-2 px-2 sm:px-3 text-[11px] sm:text-xs font-headline font-bold tracking-wider border-2 transition-all flex items-center justify-center space-x-1 uppercase text-center cursor-pointer ${
                    activeTab === 'code'
                      ? 'border-primary bg-primary-container text-primary shadow-[2px_2px_0px_#1a1a1a]'
                      : 'border-transparent bg-transparent text-on-surface-variant hover:text-primary'
                  }`}
                >
                  <AppIcon name="pin" className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">Enter 6-digit code</span>
                </button>
                <button
                  id="tab-pwd"
                  type="button"
                  onClick={() => {
                    setActiveTab('password');
                    setError(null);
                  }}
                  className={`w-full py-2 px-2 sm:px-3 text-[11px] sm:text-xs font-headline font-bold tracking-wider border-2 transition-all flex items-center justify-center space-x-1 uppercase text-center cursor-pointer ${
                    activeTab === 'password'
                      ? 'border-primary bg-primary-container text-primary shadow-[2px_2px_0px_#1a1a1a]'
                      : 'border-transparent bg-transparent text-on-surface-variant hover:text-primary'
                  }`}
                >
                  <AppIcon name="key" className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">Password</span>
                </button>
              </div>

              {/* Tab Content 1: 6-Digit Share Code Flow */}
              {activeTab === 'code' && (
                <form onSubmit={handleCodeSubmit} className="flex flex-col gap-4 sm:gap-5" id="content-code">
                  <div>
                    <label className="block font-headline text-xs font-bold text-primary uppercase tracking-wide">
                      Enter your code
                    </label>
                    <p className="font-body text-xs text-on-surface-variant mt-1 leading-relaxed">
                      Enter the 6-digit code shown on your phone.
                    </p>
                  </div>

                  {/* 6 Discrete Digit Inputs with Bauhaus Borders */}
                  <div className="flex items-center justify-between gap-1 sm:gap-2">
                    {digits.map((digit, idx) => (
                      <React.Fragment key={idx}>
                        {idx === 3 && (
                          <div className="w-2 sm:w-3 h-0.5 bg-primary shrink-0 mx-0.5" />
                        )}
                        <input
                          ref={(el) => {
                            inputRefs.current[idx] = el;
                          }}
                          data-index={idx}
                          maxLength={1}
                          type="text"
                          inputMode="numeric"
                          autoComplete="off"
                          pattern="[0-9]*"
                          value={digit}
                          placeholder={idx >= 3 && !digit ? '•' : ''}
                          onChange={(e) => handleDigitChange(idx, e.target.value)}
                          onKeyDown={(e) => handleKeyDown(idx, e)}
                          onPaste={handlePaste}
                          onFocus={(e) => e.target.select()}
                          className="pin-box w-10 h-13 sm:w-14 sm:h-16 text-center font-headline font-bold text-xl sm:text-2xl bg-surface-container-lowest border-2 border-primary shadow-[2px_2px_0px_#1a1a1a] sm:shadow-[3px_3px_0px_#1a1a1a] focus:bg-primary-container focus:outline-none transition-all text-primary placeholder:text-outline-variant"
                        />
                      </React.Fragment>
                    ))}
                  </div>

                  {/* Role & Connection Details */}
                  <div className="flex flex-col gap-2">
                    <div className="flex items-center justify-between text-[11px] font-headline font-bold px-3 py-2 bg-surface-container-low border-2 border-primary">
                      <span className="text-primary flex items-center gap-1.5">
                        <AppIcon name="verified_user" className="w-4 h-4 text-secondary shrink-0" />
                        Session status not verified
                      </span>
                      <span className="font-body text-[10px] font-semibold text-on-surface-variant flex items-center gap-1">
                        <AppIcon name="encrypted" className="w-3.5 h-3.5 shrink-0" />
                        Transport security not reported
                      </span>
                    </div>
                  </div>

                  {/* Primary Action CTA */}
                  <button
                    type="submit"
                    disabled={isConnecting}
                    className="w-full py-3.5 sm:py-4 bg-primary-container hover:bg-primary-fixed-dim text-primary font-headline text-sm sm:text-base font-bold tracking-wider uppercase border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] sm:shadow-[5px_5px_0px_#1a1a1a] active:translate-x-1 active:translate-y-1 active:shadow-[1px_1px_0px_#1a1a1a] transition-all flex items-center justify-center space-x-2 cursor-pointer disabled:opacity-50"
                  >
                    <span>{isConnecting ? 'Connecting to phone...' : 'Connect to phone'}</span>
                    <AppIcon name={isConnecting ? 'sync' : 'arrow_forward'} className="w-5 h-5 shrink-0" />
                  </button>

                  {/* Secondary Pairing Shortcuts */}
                  <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                    <button
                      type="button"
                      onClick={() => setShowQRModal(true)}
                      className="flex items-center space-x-2 text-xs font-headline font-bold text-primary hover:text-tertiary transition-colors cursor-pointer"
                    >
                      <span className="w-6 h-6 border-2 border-primary bg-surface-container-lowest flex items-center justify-center shadow-[1px_1px_0px_#1a1a1a]">
                        <AppIcon name="qr_code_scanner" className="w-3.5 h-3.5 text-primary" />
                      </span>
                      <span className="underline underline-offset-4 decoration-2">Scan QR code</span>
                    </button>
                    <button
                      id="link-owner-login"
                      type="button"
                      onClick={() => {
                        setActiveTab('password');
                        setError(null);
                      }}
                      className="text-xs font-headline font-semibold text-on-surface-variant hover:text-primary transition-colors underline underline-offset-2 cursor-pointer"
                    >
                      Log in with password
                    </button>
                  </div>
                </form>
              )}

              {/* Tab Content 2: Owner Password Flow */}
              {activeTab === 'password' && (
                <form onSubmit={handlePasswordSubmit} className="flex flex-col gap-4" id="content-pwd">
                  <div>
                    <label className="block font-headline text-xs font-bold text-primary uppercase tracking-wide">
                      NODE OWNER PASSWORD
                    </label>
                    <p className="font-body text-xs text-on-surface-variant mt-1 leading-relaxed">
                      Enter the password established during setup on your Android phone.
                    </p>
                  </div>

                  <div className="relative">
                    <input
                      id="master-password"
                      name="password"
                      autoComplete="current-password"
                      type={showPassword ? 'text' : 'password'}
                      value={password}
                      onChange={(e) => setPassword(e.target.value)}
                      placeholder="Enter node password"
                      autoFocus
                      className="w-full h-12 px-4 pr-12 bg-surface-container-lowest border-2 border-primary shadow-[3px_3px_0px_#1a1a1a] font-headline text-sm text-primary focus:bg-surface-bright focus:outline-none"
                    />
                    <button
                      id="toggle-pwd-visibility"
                      type="button"
                      onClick={() => setShowPassword(!showPassword)}
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-primary hover:opacity-75 cursor-pointer"
                    >
                      <AppIcon name={showPassword ? 'visibility_off' : 'visibility'} className="w-5 h-5" />
                    </button>
                  </div>

                  <div className="bg-surface-container-low border-2 border-primary p-3 text-[11px] font-body text-on-surface-variant leading-relaxed">
                    <div className="flex items-center gap-1.5 font-headline font-bold text-primary mb-1">
                      <AppIcon name="security" className="w-4 h-4 text-tertiary shrink-0" />
                       HOST AUTHENTICATION FLOW
                    </div>
                     This screen submits the password to the configured authentication callback. Password storage and transport details are not reported here.
                   </div>

                  <button
                    type="submit"
                    disabled={isConnecting}
                    className="w-full py-3.5 sm:py-4 bg-primary text-on-primary hover:bg-neutral-800 font-headline text-sm sm:text-base font-bold tracking-wider uppercase border-2 border-primary shadow-[4px_4px_0px_#1a1a1a] sm:shadow-[5px_5px_0px_#1a1a1a] active:translate-x-1 active:translate-y-1 active:shadow-[1px_1px_0px_#1a1a1a] transition-all flex items-center justify-center space-x-2 cursor-pointer disabled:opacity-50"
                  >
                    <span>{isConnecting ? 'Authenticating...' : 'Authenticate with Phone'}</span>
                    <AppIcon name={isConnecting ? 'sync' : 'lock_open'} className="w-5 h-5 shrink-0" />
                  </button>

                  <div className="flex justify-end pt-1">
                    <button
                      type="button"
                      onClick={() => {
                        setActiveTab('code');
                        setError(null);
                      }}
                      className="text-xs font-headline font-semibold text-on-surface-variant hover:text-primary transition-colors underline underline-offset-2 cursor-pointer"
                    >
                      Use 6-digit connect code instead
                    </button>
                  </div>
                </form>
              )}

              {/* Tunnel & Latency Diagnostic Strip */}
              <div className="border-t-2 border-primary pt-3.5 mt-0.5 flex flex-wrap items-center justify-between gap-2 text-[10px] sm:text-[11px] font-mono font-medium text-primary bg-surface-container-lowest">
                <div className="flex items-center space-x-2">
                   <span className="w-2 h-2 bg-outline-variant border border-primary shrink-0"></span>
                   <span className="font-headline font-bold text-xs uppercase tracking-tight">
                     Connection status unavailable
                   </span>
                 </div>
                 <div className="flex items-center space-x-1.5 text-on-surface-variant text-[11px] font-body font-medium">
                   <AppIcon name="lock" className="w-3.5 h-3.5 shrink-0" />
                   <span>Transport and encryption status unavailable</span>
                 </div>
              </div>

            </div>
          </div>

        </div>
      </main>

      {/* QR Code Guidance Modal */}
      {showQRModal && (
        <div className="fixed inset-0 z-50 bg-black/60 flex items-center justify-center p-4">
          <div className="w-full max-w-sm bg-surface-container-lowest border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] p-6 flex flex-col gap-4 animate-in fade-in zoom-in-95 duration-150">
            <div className="flex items-center justify-between border-b-2 border-primary pb-3">
              <div className="flex items-center gap-2">
                <AppIcon name="qr_code_scanner" className="w-5 h-5 text-primary" />
                <h3 className="font-headline font-bold text-sm uppercase text-primary">Scan QR Code</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowQRModal(false)}
                className="text-primary hover:opacity-75 font-headline font-bold text-base cursor-pointer"
              >
                ✕
              </button>
            </div>
            <p className="font-body text-xs text-on-surface-variant leading-relaxed">
              1. Open the <strong>Enablit</strong> app on your Android device.<br />
              2. Tap <strong>Show Pairing QR</strong> or check the 6-digit code on screen.<br />
              3. Scan the QR code with your device or enter the digits here.
            </p>
            <button
              type="button"
              onClick={() => setShowQRModal(false)}
              className="w-full py-2.5 bg-primary text-on-primary font-headline font-bold text-xs uppercase border-2 border-primary shadow-[2px_2px_0px_#ffcc00] hover:bg-primary-container hover:text-on-primary-container transition-all cursor-pointer"
            >
              Understood
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
