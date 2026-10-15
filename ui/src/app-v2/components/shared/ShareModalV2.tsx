import React, { useState } from 'react';
import type { FileNode } from '../../../../src/app/components/web/console/types';

interface ShareModalV2Props {
  item: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onCreateShare: (params: {
    folderPath: string;
    role: 'VIEWER' | 'EDITOR' | 'MANAGER';
    password?: string;
    expiry?: string;
  }) => Promise<string> | string;
  connectCode?: string;
}

export const ShareModalV2: React.FC<ShareModalV2Props> = ({
  item,
  isOpen,
  onClose,
  onCreateShare,
  connectCode = '842910',
}) => {
  const [role, setRole] = useState<'VIEWER' | 'EDITOR' | 'MANAGER'>('VIEWER');
  const [expiry, setExpiry] = useState('24h');
  const [requirePassword, setRequirePassword] = useState(false);
  const [passkey, setPasskey] = useState('enablit#9841');
  const [generatedLink, setGeneratedLink] = useState('');
  const [copied, setCopied] = useState(false);
  const [isGenerating, setIsGenerating] = useState(false);

  if (!isOpen || !item) return null;

  const displayCode = (connectCode || '842910').replace(/\D/g, '').padEnd(6, '0').slice(0, 6);
  const digits = displayCode.split('');

  const handleGenerate = async () => {
    setIsGenerating(true);
    try {
      const link = await onCreateShare({
        folderPath: item.path,
        role,
        password: requirePassword ? passkey : undefined,
        expiry,
      });
      setGeneratedLink(link);
    } finally {
      setIsGenerating(false);
    }
  };

  const handleCopy = () => {
    const textToCopy = generatedLink || `${window.location.origin}/#/share/${item.id}?nodeId=${connectCode}`;
    navigator.clipboard.writeText(textToCopy);
    setCopied(true);
    setTimeout(() => setCopied(false), 2000);
  };

  return (
    <div className="fixed inset-0 top-0 left-0 right-0 bottom-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-primary/45 backdrop-blur-sm overflow-y-auto">
      <div className="relative w-full max-w-2xl bg-surface-bright border-2 border-primary shadow-[8px_8px_0px_#1a1a1a] flex flex-col my-8 animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-primary text-on-primary px-5 py-3 border-b-2 border-primary flex items-center justify-between select-none">
          <div className="flex items-center gap-2.5">
            <div className="w-7 h-7 bg-primary-container text-on-primary-container border border-on-primary flex items-center justify-center shadow-[1px_1px_0px_#ffffff]">
              <span className="material-symbols-outlined text-[18px]">share</span>
            </div>
            <div className="flex flex-col">
              <h2 className="font-headline font-extrabold text-sm uppercase tracking-wider text-on-primary leading-tight">
                Share &amp; Access Permissions
              </h2>
              <span className="text-[9px] font-mono tracking-widest text-primary-fixed uppercase">
                Direct P2P Sockets • End-to-End Tunnel
              </span>
            </div>
          </div>
          <button
            onClick={onClose}
            className="w-7 h-7 bg-primary-container text-on-primary-container border-2 border-primary flex items-center justify-center font-headline font-black text-sm shadow-[2px_2px_0px_#ffffff] hover:bg-secondary hover:text-surface transition-all active:translate-x-0.5 active:translate-y-0.5"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <div className="p-6 flex flex-col gap-6 max-h-[80vh] overflow-y-auto">
          {/* Target Item Preview */}
          <div className="bg-surface-container-lowest border-2 border-primary p-3 flex items-center justify-between gap-4 shadow-[3px_3px_0px_#1a1a1a]">
            <div className="flex items-center gap-3 min-w-0">
              <div className="w-12 h-12 bg-secondary border-2 border-primary flex flex-col items-center justify-center text-surface shrink-0 shadow-[2px_2px_0px_#1a1a1a]">
                <span className="material-symbols-outlined text-[20px] leading-none">
                  {item.isDirectory ? 'folder' : 'movie'}
                </span>
                <span className="text-[8px] font-headline font-extrabold uppercase mt-0.5 tracking-tighter">
                  {item.isDirectory ? 'DIR' : 'FILE'}
                </span>
              </div>
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  <h3 className="font-headline font-bold text-sm uppercase text-on-surface truncate">
                    {item.name}
                  </h3>
                  <span className="px-1.5 py-0.2 bg-primary text-on-primary text-[10px] font-headline font-bold uppercase shrink-0">
                    {item.size ? `${(item.size / (1024 * 1024)).toFixed(1)} MB` : 'Folder'}
                  </span>
                </div>
                <p className="text-[11px] font-mono text-on-surface-variant truncate mt-0.5 flex items-center gap-1">
                  <span className="material-symbols-outlined text-[13px] text-secondary">phone_android</span>
                  {item.path}
                </p>
              </div>
            </div>
            <div className="hidden sm:flex flex-col items-end shrink-0">
              <span className="text-[9px] font-headline font-extrabold uppercase px-1.5 py-0.5 border border-primary bg-primary-container text-on-primary-container">
                Local Node Sync
              </span>
              <span className="text-[10px] text-on-surface-variant font-mono mt-1">Direct Wi-Fi Lane</span>
            </div>
          </div>

          {/* Direct Peer Link Section */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <label className="text-xs font-headline font-extrabold uppercase tracking-wider text-on-surface flex items-center gap-1.5">
                <span className="w-2 h-2 bg-secondary" />
                Direct P2P Link (Decentralized)
              </label>
              <span className="text-[10px] font-headline font-bold uppercase text-on-surface-variant">
                Zero Cloud Relay
              </span>
            </div>
            <div className="flex flex-col sm:flex-row items-stretch gap-2">
              <div className="relative flex-1">
                <input
                  readOnly
                  value={generatedLink || `${window.location.origin}/#/share/${item.id}?nodeId=${connectCode}`}
                  className="w-full bg-surface-bright border-2 border-primary py-2 px-3 font-mono text-xs text-on-surface select-all focus:outline-none shadow-[2px_2px_0px_#1a1a1a]"
                  type="text"
                />
              </div>
              <button
                onClick={handleCopy}
                className="flex items-center justify-center gap-1.5 px-4 py-2 bg-primary-container text-on-primary-container border-2 border-primary font-headline font-bold text-xs uppercase tracking-wider shadow-[3px_3px_0px_#1a1a1a] hover:bg-primary hover:text-on-primary transition-all active:translate-x-0.5 active:translate-y-0.5 shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">
                  {copied ? 'check' : 'content_copy'}
                </span>
                <span>{copied ? 'Copied!' : 'Copy Link'}</span>
              </button>
            </div>
          </div>

          {/* 6-Digit Direct Peer Code Block */}
          <div className="bg-surface-container border-2 border-primary p-4 shadow-[4px_4px_0px_#1a1a1a] flex flex-col gap-3">
            <div className="flex items-center justify-between">
              <div className="flex flex-col">
                <span className="font-headline font-extrabold text-xs uppercase tracking-wider text-on-surface flex items-center gap-1.5">
                  <span className="material-symbols-outlined text-[16px] text-tertiary">dialpad</span>
                  Or Connect via 6-Digit Direct Node Code
                </span>
                <span className="text-[10px] font-body text-on-surface-variant">
                  Enter code in receiver Enablit terminal or camera scanner.
                </span>
              </div>
            </div>
            {/* Digits Display */}
            <div className="flex items-center justify-center gap-2 sm:gap-2.5 py-2">
              {digits.slice(0, 3).map((d, i) => (
                <div
                  key={`d1-${i}`}
                  className="w-10 h-12 sm:w-12 sm:h-14 bg-surface-bright border-2 border-primary flex items-center justify-center font-headline font-black text-xl sm:text-2xl text-on-surface shadow-[3px_3px_0px_#1a1a1a]"
                >
                  {d}
                </div>
              ))}
              <div className="w-3 h-1 bg-primary self-center mx-1" />
              {digits.slice(3, 6).map((d, i) => (
                <div
                  key={`d2-${i}`}
                  className="w-10 h-12 sm:w-12 sm:h-14 bg-surface-bright border-2 border-primary flex items-center justify-center font-headline font-black text-xl sm:text-2xl text-on-surface shadow-[3px_3px_0px_#1a1a1a]"
                >
                  {d}
                </div>
              ))}
            </div>
          </div>

          {/* Peer Permission Role Selector */}
          <div className="flex flex-col gap-2.5">
            <span className="text-xs font-headline font-extrabold uppercase tracking-wider text-on-surface flex items-center gap-1.5">
              <span className="w-2 h-2 bg-primary" />
              Peer Permission Role
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-3 gap-3">
              {/* Viewer */}
              <div
                onClick={() => setRole('VIEWER')}
                className={`cursor-pointer relative p-3 border-2 border-primary flex flex-col justify-between transition-all select-none ${
                  role === 'VIEWER'
                    ? 'bg-primary-container text-on-primary-container shadow-[4px_4px_0px_#1a1a1a]'
                    : 'bg-surface-bright hover:bg-surface-container shadow-[2px_2px_0px_#1a1a1a]'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <span className="font-headline font-black text-xs uppercase flex items-center gap-1 tracking-tight">
                      👀 Viewer
                    </span>
                    <div className="w-4 h-4 rounded-full border-2 border-primary bg-surface-bright flex items-center justify-center">
                      {role === 'VIEWER' && <span className="w-2 h-2 rounded-full bg-primary block" />}
                    </div>
                  </div>
                  <p className="text-[11px] font-body text-on-surface-variant leading-snug">
                    Can view and download files. Cannot delete, modify, or upload.
                  </p>
                </div>
                <span className="mt-3 text-[9px] font-mono uppercase font-bold tracking-widest text-on-surface-variant">
                  READ-ONLY
                </span>
              </div>

              {/* Contributor / Editor */}
              <div
                onClick={() => setRole('EDITOR')}
                className={`cursor-pointer relative p-3 border-2 border-primary flex flex-col justify-between transition-all select-none ${
                  role === 'EDITOR'
                    ? 'bg-primary-container text-on-primary-container shadow-[4px_4px_0px_#1a1a1a]'
                    : 'bg-surface-bright hover:bg-surface-container shadow-[2px_2px_0px_#1a1a1a]'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <span className="font-headline font-bold text-xs uppercase flex items-center gap-1 tracking-tight">
                      ✍️ Contributor
                    </span>
                    <div className="w-4 h-4 rounded-full border-2 border-primary bg-surface-bright flex items-center justify-center">
                      {role === 'EDITOR' && <span className="w-2 h-2 rounded-full bg-primary block" />}
                    </div>
                  </div>
                  <p className="text-[11px] font-body text-on-surface-variant leading-snug">
                    Can add new files into this folder. Cannot delete or change existing items.
                  </p>
                </div>
                <span className="mt-3 text-[9px] font-mono uppercase font-bold tracking-widest text-on-surface-variant">
                  APPEND-ONLY
                </span>
              </div>

              {/* Manager */}
              <div
                onClick={() => setRole('MANAGER')}
                className={`cursor-pointer relative p-3 border-2 border-primary flex flex-col justify-between transition-all select-none ${
                  role === 'MANAGER'
                    ? 'bg-primary-container text-on-primary-container shadow-[4px_4px_0px_#1a1a1a]'
                    : 'bg-surface-bright hover:bg-surface-container shadow-[2px_2px_0px_#1a1a1a]'
                }`}
              >
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <span className="font-headline font-bold text-xs uppercase flex items-center gap-1 tracking-tight">
                      🛠️ Manager
                    </span>
                    <div className="w-4 h-4 rounded-full border-2 border-primary bg-surface-bright flex items-center justify-center">
                      {role === 'MANAGER' && <span className="w-2 h-2 rounded-full bg-primary block" />}
                    </div>
                  </div>
                  <p className="text-[11px] font-body text-on-surface-variant leading-snug">
                    Can rename, move, and organize items. No access to master node settings.
                  </p>
                </div>
                <span className="mt-3 text-[9px] font-mono uppercase font-bold tracking-widest text-on-surface-variant">
                  WRITE ACCESS
                </span>
              </div>
            </div>
          </div>

          {/* Security & Expiry Settings */}
          <div className="border-2 border-primary bg-surface p-4 flex flex-col gap-4 shadow-[3px_3px_0px_#1a1a1a]">
            <div className="flex items-center justify-between border-b border-primary pb-2">
              <span className="font-headline font-extrabold text-xs uppercase tracking-wider text-on-surface flex items-center gap-1.5">
                <span className="material-symbols-outlined text-[16px] text-secondary">lock</span>
                Security &amp; Expiry Constraints
              </span>
              <span className="text-[10px] font-headline font-bold uppercase text-secondary">
                Local Policy Enforced
              </span>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {/* Expiry */}
              <div className="flex flex-col gap-1.5">
                <label className="text-[11px] font-headline font-bold uppercase text-on-surface">
                  Link Expiration
                </label>
                <div className="relative">
                  <select
                    value={expiry}
                    onChange={(e) => setExpiry(e.target.value)}
                    className="w-full bg-surface-bright border-2 border-primary py-2 pl-3 pr-8 font-body text-xs text-on-surface appearance-none focus:outline-none shadow-[2px_2px_0px_#1a1a1a] cursor-pointer"
                  >
                    <option value="24h">24 Hours (Recommended for P2P)</option>
                    <option value="1h">1 Hour (Ultra-Secure Session)</option>
                    <option value="7d">7 Days (Extended Direct Lane)</option>
                    <option value="single">Single Use (Self-Destructs After Download)</option>
                  </select>
                  <span className="material-symbols-outlined absolute right-2.5 top-2.5 pointer-events-none text-[18px]">
                    expand_more
                  </span>
                </div>
              </div>

              {/* Password */}
              <div className="flex flex-col gap-1.5">
                <div className="flex items-center justify-between">
                  <label htmlFor="pass-check" className="text-[11px] font-headline font-bold uppercase text-on-surface flex items-center gap-1.5 cursor-pointer">
                    Require Password
                  </label>
                  <input
                    id="pass-check"
                    checked={requirePassword}
                    onChange={(e) => setRequirePassword(e.target.checked)}
                    className="w-4 h-4 border-2 border-primary accent-primary cursor-pointer"
                    type="checkbox"
                  />
                </div>
                <div className="relative">
                  <input
                    disabled={!requirePassword}
                    value={passkey}
                    onChange={(e) => setPasskey(e.target.value)}
                    placeholder="Enter access passkey"
                    className="w-full bg-surface-bright border-2 border-primary py-2 pl-3 pr-8 font-mono text-xs text-on-surface focus:outline-none shadow-[2px_2px_0px_#1a1a1a] disabled:opacity-50"
                    type="text"
                  />
                  <span className="material-symbols-outlined absolute right-2.5 top-2.5 text-[16px] text-on-surface-variant">
                    key
                  </span>
                </div>
              </div>
            </div>
          </div>
        </div>

        {/* Modal Footer */}
        <div className="bg-surface-container-high px-6 py-4 border-t-2 border-primary flex items-center justify-between gap-3">
          <div className="hidden sm:flex items-center gap-1 text-[11px] font-mono text-on-surface-variant uppercase">
            <span className="material-symbols-outlined text-[15px] text-primary">verified_user</span>
            Zero-Knowledge P2P Handshake
          </div>
          <div className="flex items-center gap-3 w-full sm:w-auto justify-end">
            <button
              onClick={onClose}
              className="w-1/2 sm:w-auto px-5 py-2.5 bg-surface-bright text-on-surface border-2 border-primary font-headline text-xs font-bold uppercase tracking-wider hover:bg-surface-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[3px_3px_0px_#1a1a1a]"
            >
              Close
            </button>
            <button
              onClick={handleGenerate}
              disabled={isGenerating}
              className="w-1/2 sm:w-auto flex items-center justify-center gap-2 px-6 py-2.5 bg-primary text-on-primary border-2 border-primary font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-primary-container hover:text-on-primary-container transition-all active:translate-x-0.5 active:translate-y-0.5 shadow-[4px_4px_0px_#ffcc00]"
            >
              <span className="material-symbols-outlined text-[18px]">vpn_key</span>
              <span>{isGenerating ? 'Generating...' : 'Update Permissions'}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
