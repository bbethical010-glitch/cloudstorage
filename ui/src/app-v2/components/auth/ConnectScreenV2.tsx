import { consoleRouteFor, parseConsoleTarget } from '../../lib/consoleTarget';
import React, { useState, useRef, useEffect } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';

export interface ConnectScreenV2Props {
  onConnect: (code: string, password?: string) => Promise<void> | void;
  defaultConnectCode?: string;
  phoneName?: string;
  storageInfo?: string;
}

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
  const [targetInput, setTargetInput] = useState('');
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
  const handleCodeSubmit = (e: React.FormEvent) => {
    e.preventDefault();
    const nodeId = parseConsoleTarget(targetInput);
    if (!nodeId) {
      setError('That is not a console link or node ID from the Enablit app. Copy the console link from the app\'s Home screen.');
      return;
    }
    setError(null);
    // Selects the node only; the console then asks for the host sign-in.
    window.location.hash = consoleRouteFor(nodeId);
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
    <div className="bg-gs-bg font-body text-gs-text min-h-screen flex flex-col justify-center bg-[radial-gradient(#1a1a1a_1px,transparent_1px)] [background-size:24px_24px] antialiased select-none">
      <main className="w-full flex-1 flex items-center justify-center py-8 sm:py-12 px-4 sm:px-6 lg:px-8">
        <div className="w-full max-w-[560px] flex flex-col mx-auto animate-in fade-in duration-300">
          
          {/* System Architecture Breadcrumb & Status */}
          <div className="w-full flex flex-wrap items-center justify-between gap-2.5 mb-3.5">
            <div className="flex items-center space-x-2">
              <div className="w-3.5 h-3.5 bg-gs-text border-2 border-gs-border"></div>
              <span className="font-headline font-bold text-xs uppercase tracking-wider text-gs-text">
                Enablit
              </span>
            </div>
            <div className="flex items-center space-x-2 bg-gs-surface-3 px-2.5 py-1 border-2 border-gs-border">
              <span className="w-2 h-2 rounded-full bg-gs-success animate-pulse inline-block"></span>
              <span className="font-headline text-[11px] font-bold uppercase tracking-tight text-gs-text">
                Ready to connect
              </span>
            </div>
          </div>

          {/* Primary Authentication & Pairing Card */}
          <div className="w-full bg-gs-surface border-2 border-gs-border flex flex-col">
            
            {/* Top Header Banner (Bauhaus Yellow Bar) */}
            <div className="bg-gs-primary-subtle border-b-2 border-gs-border p-3.5 sm:p-4 flex flex-wrap items-center justify-between gap-3">
              <div className="flex items-center space-x-3 min-w-0">
                <div className="w-9 h-9 bg-gs-surface border-2 border-gs-border flex items-center justify-center shrink-0">
                  <AppIcon name="smartphone" className="w-5 h-5 text-gs-text" />
                </div>
                <div className="min-w-0">
                   <h1 className="font-headline font-bold text-sm sm:text-base leading-none tracking-tight text-gs-text uppercase truncate">
                     Connect to Phone
                   </h1>
                   <p className="font-body text-[10px] sm:text-[11px] text-gs-text/80 uppercase font-semibold mt-1">
                     Authenticate before accessing files
                   </p>
                 </div>
               </div>
               <span className="bg-gs-surface text-gs-text font-headline text-[11px] sm:text-xs font-bold px-2.5 py-1 border-2 border-gs-border uppercase tracking-wider shrink-0">
                 Connection pending
               </span>
            </div>

            <div className="p-4 sm:p-6 lg:p-7 flex flex-col gap-5 sm:gap-6">
              
              {/* Optional Error Alert Banner */}
              {error && (
                <div
                  role="alert"
                  className="p-3 bg-gs-error-bg text-gs-error border-2 border-gs-error font-headline text-xs font-bold uppercase flex items-center gap-2"
                >
                  <AppIcon name="circle-alert" className="w-4 h-4 text-gs-error shrink-0" />
                  <span>{error}</span>
                </div>
              )}

              {/* Detected Target Node Identity Block */}
              <div className="bg-gs-surface-2 border-2 border-gs-border p-3.5 sm:p-4">
                <div className="flex flex-col sm:flex-row sm:items-start justify-between gap-3">
                  <div className="flex items-start space-x-3">
                    <div className="mt-0.5 w-8 h-8 bg-gs-surface border-2 border-gs-border flex items-center justify-center shrink-0">
                      <AppIcon name="smartphone-nfc" className="w-4 h-4 text-gs-text" />
                    </div>
                    <div className="min-w-0">
                      <div className="flex items-center space-x-2">
                        <span className="font-headline font-bold text-xs sm:text-sm text-gs-text uppercase tracking-tight">
                           {phoneName || 'Host name unavailable'}
                        </span>
                      </div>
                      <div className="flex items-center space-x-1.5 mt-1">
                         <span className="w-2 h-2 rounded-full bg-gs-border shrink-0"></span>
                         <span className="font-body text-[10px] sm:text-[11px] font-semibold text-gs-text truncate">
                           Connection status unavailable
                         </span>
                      </div>
                      <div className="text-[10px] sm:text-[11px] text-gs-text-2 font-medium mt-1 font-body">
                         {storageInfo || 'Storage capacity unavailable'}
                       </div>
                    </div>
                  </div>
                  <button
                    id="switch-node-btn"
                    type="button"
                    onClick={() => setShowSwitchNode(!showSwitchNode)}
                    className="self-start sm:self-auto bg-gs-surface text-[11px] font-headline font-bold text-gs-on-primary px-2.5 py-1.5 sm:py-1 border-2 border-gs-border hover:bg-gs-primary active: transition-all uppercase whitespace-nowrap cursor-pointer"
                  >
                    {showSwitchNode ? 'Close' : 'Switch phone'}
                  </button>
                </div>

                {/* Inline switch target dialog */}
                {showSwitchNode && (
                  <form onSubmit={handleApplySwitchNode} className="mt-3 pt-3 border-t-2 border-gs-border/20 flex flex-col gap-2">
                    <label className="font-headline text-[10px] font-bold uppercase tracking-wider text-gs-text-2">
                      Custom Device Name or Node ID
                    </label>
                    <div className="flex gap-2">
                      <input
                        type="text"
                        value={customNodeInput}
                        onChange={(e) => setCustomNodeInput(e.target.value)}
                        placeholder="e.g. Galaxy S24 or Pixel 8"
                        className="flex-1 bg-gs-surface border-2 border-gs-border py-1.5 px-3 font-headline text-xs font-bold text-gs-text focus:outline-none"
                      />
                      <button
                        type="submit"
                        className="px-3 py-1.5 bg-gs-text text-gs-bg font-headline text-xs font-bold uppercase border-2 border-gs-border hover:bg-gs-primary hover:text-gs-on-primary transition-all cursor-pointer"
                      >
                        Set
                      </button>
                    </div>
                  </form>
                )}
              </div>

              {/* Segmented Mode Tabs (Brutalist style) */}
              <div className="grid grid-cols-2 gap-1.5 sm:gap-2 bg-gs-surface-2 p-1 border-2 border-gs-border">
                <button
                  id="tab-code"
                  type="button"
                  onClick={() => {
                    setActiveTab('code');
                    setError(null);
                  }}
                  className={`w-full py-2 px-2 sm:px-3 text-[11px] sm:text-xs font-headline font-bold tracking-wider border-2 transition-all flex items-center justify-center space-x-1 uppercase text-center cursor-pointer ${
                    activeTab === 'code'
                      ? 'border-gs-border bg-gs-primary-subtle text-gs-primary-text '
                      : 'border-transparent bg-transparent text-gs-text-2 hover:text-gs-on-primary'
                  }`}
                >
                  <AppIcon name="hash" className="w-3.5 h-3.5 shrink-0" />
                  <span className="truncate">Console link</span>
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
                      ? 'border-gs-border bg-gs-primary-subtle text-gs-primary-text '
                      : 'border-transparent bg-transparent text-gs-text-2 hover:text-gs-on-primary'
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
                    <label htmlFor="console-target" className="block font-headline text-xs font-bold text-gs-text uppercase tracking-wide">
                      Open your phone's console
                    </label>
                    <p className="font-body text-xs text-gs-text-2 mt-1 leading-relaxed">
                      In the Enablit app, copy the console link from Home and paste it here (or paste the node ID). You will sign in on the next screen.
                    </p>
                  </div>

                  {/* S17: the phone gives a console link or node ID; a short numeric code cannot select a node. */}
                  <input
                    id="console-target"
                    type="text"
                    inputMode="url"
                    autoComplete="off"
                    autoCapitalize="none"
                    spellCheck={false}
                    aria-label="Console link or node ID"
                    value={targetInput}
                    onChange={(e) => { setTargetInput(e.target.value); setError(null); }}
                    placeholder="https://…/node/… or the 64-character node ID"
                    className="w-full h-12 px-4 bg-gs-surface border-2 border-gs-border font-mono text-sm text-gs-text focus:bg-gs-surface focus:outline-none"
                  />

                  {/* Role & Connection Details */}
                  <div className="flex flex-col gap-2">
                    <div className="flex items-center justify-between text-[11px] font-headline font-bold px-3 py-2 bg-gs-surface-2 border-2 border-gs-border">
                      <span className="text-gs-text flex items-center gap-1.5">
                        <AppIcon name="shield-check" className="w-4 h-4 text-gs-primary-text shrink-0" />
                        Session status not verified
                      </span>
                      <span className="font-body text-[10px] font-semibold text-gs-text-2 flex items-center gap-1">
                        <AppIcon name="lock-keyhole" className="w-3.5 h-3.5 shrink-0" />
                        Transport security not reported
                      </span>
                    </div>
                  </div>

                  {/* Primary Action CTA */}
                  <button
                    type="submit"
                    disabled={isConnecting}
                    className="w-full py-3.5 sm:py-4 bg-gs-primary hover:bg-gs-primary text-gs-on-primary font-headline text-sm sm:text-base font-bold tracking-wider uppercase border-2 border-gs-border transition-all flex items-center justify-center space-x-2 cursor-pointer disabled:opacity-50"
                  >
                    <span>{isConnecting ? 'Connecting to phone...' : 'Connect to phone'}</span>
                    <AppIcon name={isConnecting ? 'refresh-cw' : 'arrow-right'} className={`w-5 h-5 shrink-0 ${isConnecting ? 'motion-safe:animate-spin' : ''}`} />
                  </button>

                  {/* Secondary Pairing Shortcuts */}
                  <div className="flex flex-wrap items-center justify-between gap-2 pt-1">
                    <button
                      type="button"
                      onClick={() => setShowQRModal(true)}
                      className="flex items-center space-x-2 text-xs font-headline font-bold text-gs-text hover:text-gs-info transition-colors cursor-pointer"
                    >
                      <span className="w-6 h-6 border-2 border-gs-border bg-gs-surface flex items-center justify-center">
                        <AppIcon name="scan-qr-code" className="w-3.5 h-3.5 text-gs-text" />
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
                      className="text-xs font-headline font-semibold text-gs-text-2 hover:text-gs-text transition-colors underline underline-offset-2 cursor-pointer"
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
                    <label className="block font-headline text-xs font-bold text-gs-text uppercase tracking-wide">
                      NODE OWNER PASSWORD
                    </label>
                    <p className="font-body text-xs text-gs-text-2 mt-1 leading-relaxed">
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
                      className="w-full h-12 px-4 pr-12 bg-gs-surface border-2 border-gs-border font-headline text-sm text-gs-text focus:bg-gs-surface focus:outline-none"
                    />
                    <button
                      id="toggle-pwd-visibility"
                      type="button"
                      aria-label={showPassword ? 'Hide password' : 'Show password'}
                      aria-pressed={showPassword}
                      onClick={() => setShowPassword(!showPassword)}
                      className="absolute right-3 top-1/2 -translate-y-1/2 text-gs-text hover:opacity-75 cursor-pointer"
                    >
                      <AppIcon name={showPassword ? 'eye-off' : 'eye'} className="w-5 h-5" />
                    </button>
                  </div>

                  <div className="bg-gs-surface-2 border-2 border-gs-border p-3 text-[11px] font-body text-gs-text-2 leading-relaxed">
                    <div className="flex items-center gap-1.5 font-headline font-bold text-gs-text mb-1">
                      <AppIcon name="shield" className="w-4 h-4 text-gs-info shrink-0" />
                       HOST AUTHENTICATION FLOW
                    </div>
                     This screen submits the password to the configured authentication callback. Password storage and transport details are not reported here.
                   </div>

                  <button
                    type="submit"
                    disabled={isConnecting}
                    className="w-full py-3.5 sm:py-4 bg-gs-text text-gs-bg hover:bg-gs-text font-headline text-sm sm:text-base font-bold tracking-wider uppercase border-2 border-gs-border transition-all flex items-center justify-center space-x-2 cursor-pointer disabled:opacity-50"
                  >
                    <span>{isConnecting ? 'Authenticating...' : 'Authenticate with Phone'}</span>
                    <AppIcon name={isConnecting ? 'refresh-cw' : 'lock-open'} className={`w-5 h-5 shrink-0 ${isConnecting ? 'motion-safe:animate-spin' : ''}`} />
                  </button>

                  <div className="flex justify-end pt-1">
                    <button
                      type="button"
                      onClick={() => {
                        setActiveTab('code');
                        setError(null);
                      }}
                      className="text-xs font-headline font-semibold text-gs-text-2 hover:text-gs-text transition-colors underline underline-offset-2 cursor-pointer"
                    >
                      Use 6-digit connect code instead
                    </button>
                  </div>
                </form>
              )}

              {/* Tunnel & Latency Diagnostic Strip */}
              <div className="border-t-2 border-gs-border pt-3.5 mt-0.5 flex flex-wrap items-center justify-between gap-2 text-[10px] sm:text-[11px] font-mono font-medium text-gs-text bg-gs-surface">
                <div className="flex items-center space-x-2">
                   <span className="w-2 h-2 bg-gs-border border border-gs-border shrink-0"></span>
                   <span className="font-headline font-bold text-xs uppercase tracking-tight">
                     Connection status unavailable
                   </span>
                 </div>
                 <div className="flex items-center space-x-1.5 text-gs-text-2 text-[11px] font-body font-medium">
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
        <div className="fixed inset-0 z-50 bg-gs-text/60 flex items-center justify-center p-4">
          <div className="w-full max-w-sm bg-gs-surface border-2 border-gs-border p-6 flex flex-col gap-4 animate-in fade-in zoom-in-95 duration-150">
            <div className="flex items-center justify-between border-b-2 border-gs-border pb-3">
              <div className="flex items-center gap-2">
                <AppIcon name="scan-qr-code" className="w-5 h-5 text-gs-text" />
                <h3 className="font-headline font-bold text-sm uppercase text-gs-text">Scan QR Code</h3>
              </div>
              <button
                type="button"
                onClick={() => setShowQRModal(false)}
                className="text-gs-text hover:opacity-75 font-headline font-bold text-base cursor-pointer"
              >
                ✕
              </button>
            </div>
            <p className="font-body text-xs text-gs-text-2 leading-relaxed">
              1. Open the <strong>Enablit</strong> app on your Android device.<br />
              2. Tap <strong>Show Pairing QR</strong> or check the 6-digit code on screen.<br />
              3. Scan the QR code with your device or enter the digits here.
            </p>
            <button
              type="button"
              onClick={() => setShowQRModal(false)}
              className="w-full py-2.5 bg-gs-text text-gs-bg font-headline font-bold text-xs uppercase border-2 border-gs-border hover:bg-gs-primary hover:text-gs-on-primary transition-all cursor-pointer"
            >
              Understood
            </button>
          </div>
        </div>
      )}
    </div>
  );
};
