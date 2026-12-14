import React, { useEffect, useRef, useState } from 'react';
import type { FileNode } from '../../../app/components/web/console/types';
import { ShareApiError, validateShareUrl, type CreateShareParams } from '../../lib/shareApi';

interface ShareModalV2Props {
  item: FileNode | null;
  isOpen: boolean;
  onClose: () => void;
  onCreateShare: (params: CreateShareParams) => Promise<string> | string;
  connectCode?: string;
  shareOrigin?: string;
}

// A new dialog/target gets a fresh session, including password and confirmed link.
export const ShareModalV2: React.FC<ShareModalV2Props> = props => !props.isOpen || !props.item ? null : (
  <ShareModalSession key={`${props.item.path}|${props.connectCode}`} {...props} item={props.item} />
);

const ShareModalSession: React.FC<ShareModalV2Props & { item: FileNode }> = ({
  item,
  onClose,
  onCreateShare,
  connectCode = '',
  shareOrigin,
}) => {
  const [role, setRole] = useState<'VIEWER' | 'EDITOR' | 'MANAGER'>('VIEWER');
  const [expiry, setExpiry] = useState('24h');
  const [requirePassword, setRequirePassword] = useState(false);
  const [passkey, setPasskey] = useState('');
  const [generatedLink, setGeneratedLink] = useState('');
  const [copied, setCopied] = useState(false);
  const [isGenerating, setIsGenerating] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const revision = useRef(0);
  const copyTimer = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);
  useEffect(() => () => { revision.current++; clearTimeout(copyTimer.current); }, []);

  const invalidate = () => {
    revision.current++;
    setGeneratedLink('');
    setCopied(false);
    setError(null);
    clearTimeout(copyTimer.current);
  };

  const handleGenerate = async () => {
    if (isGenerating) return;
    invalidate();
    if (requirePassword && (passkey.length < 8 || passkey.length > 1024)) {
      setError('Share passwords must contain 8–1024 characters.');
      return;
    }
    const action = revision.current;
    setIsGenerating(true);
    try {
      const link = await onCreateShare({
        folderPath: item.path,
        isDirectory: item.isDirectory,
        role,
        password: requirePassword ? passkey : undefined,
        expiry,
      });
      if (action !== revision.current) return;
      validateShareUrl(link, connectCode, shareOrigin);
      setGeneratedLink(link);
      setPasskey('');
    } catch (failure) {
      if (action === revision.current) setError(failure instanceof ShareApiError ? failure.message : 'Could not create this share. Please try again.');
    } finally {
      if (action === revision.current) setIsGenerating(false);
    }
  };

  const handleCopy = async () => {
    if (!generatedLink || isGenerating) return;
    const action = revision.current;
    setError(null);
    setCopied(false);
    try {
      await navigator.clipboard.writeText(generatedLink);
      if (action !== revision.current) return;
      setCopied(true);
      clearTimeout(copyTimer.current);
      copyTimer.current = setTimeout(() => setCopied(false), 2000);
    } catch {
      if (action === revision.current) setError('Could not copy the link. Check clipboard permission or select and copy the confirmed link manually.');
    }
  };

  return (
    <div className="fixed inset-0 top-0 left-0 right-0 bottom-0 z-50 flex items-center justify-center p-4 sm:p-6 bg-gs-text/45 backdrop-blur-sm overflow-y-auto">
      <div role="dialog" aria-modal="true" aria-label="Share & Access Permissions" className="relative w-full max-w-2xl bg-gs-surface border-2 border-gs-border flex flex-col my-8 animate-in fade-in zoom-in-95 duration-150">
        {/* Modal Header */}
        <div className="bg-gs-text text-gs-bg px-5 py-3 border-b-2 border-gs-border flex items-center justify-between select-none">
          <div className="flex items-center gap-2.5">
            <div className="w-7 h-7 bg-gs-primary-subtle text-gs-primary-text border border-gs-border flex items-center justify-center">
              <span className="material-symbols-outlined text-[18px]">share</span>
            </div>
            <div className="flex flex-col">
              <h2 className="font-headline font-extrabold text-sm uppercase tracking-wider text-gs-bg leading-tight">
                Share &amp; Access Permissions
              </h2>
              <span className="text-[9px] font-mono tracking-widest text-gs-bg uppercase">
                Node-hosted public share
              </span>
            </div>
          </div>
          <button
            aria-label="Close share dialog"
            onClick={onClose}
            className="w-7 h-7 bg-gs-primary text-gs-on-primary border-2 border-gs-border flex items-center justify-center font-headline font-black text-sm hover:bg-gs-error-fill hover:text-gs-on-error transition-all"
          >
            ✕
          </button>
        </div>

        {/* Modal Body */}
        <div className="p-6 flex flex-col gap-6 max-h-[80vh] overflow-y-auto">
          {error && <div role="alert" className="p-3 border-2 border-gs-error bg-gs-error-bg text-gs-error text-xs font-bold">{error}</div>}
          {/* Target Item Preview */}
          <div className="bg-gs-surface border-2 border-gs-border p-3 flex items-center justify-between gap-4">
            <div className="flex items-center gap-3 min-w-0">
              <div className="w-12 h-12 bg-gs-error-bg border-2 border-gs-border flex flex-col items-center justify-center text-gs-error shrink-0">
                <span className="material-symbols-outlined text-[20px] leading-none">
                  {item.isDirectory ? 'folder' : 'movie'}
                </span>
                <span className="text-[8px] font-headline font-extrabold uppercase mt-0.5 tracking-tighter">
                  {item.isDirectory ? 'DIR' : 'FILE'}
                </span>
              </div>
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  <h3 className="font-headline font-bold text-sm uppercase text-gs-text truncate">
                    {item.name}
                  </h3>
                  <span className="px-1.5 py-0.2 bg-gs-text text-gs-bg text-[10px] font-headline font-bold uppercase shrink-0">
                    {item.size ? `${(item.size / (1024 * 1024)).toFixed(1)} MB` : 'Folder'}
                  </span>
                </div>
                <p className="text-[11px] font-mono text-gs-text-2 truncate mt-0.5 flex items-center gap-1">
                  <span className="material-symbols-outlined text-[13px] text-gs-primary-text">phone_android</span>
                  {item.path}
                </p>
              </div>
            </div>
            <div className="hidden sm:flex flex-col items-end shrink-0">
              <span className="text-[9px] font-headline font-extrabold uppercase px-1.5 py-0.5 border border-gs-border bg-gs-primary-subtle text-gs-primary-text">
                Selected node
              </span>
              <span className="text-[10px] text-gs-text-2 font-mono mt-1">{connectCode ? `#${connectCode.slice(0, 8)}` : 'Not selected'}</span>
            </div>
          </div>

          {/* Direct Peer Link Section */}
          <div className="flex flex-col gap-2">
            <div className="flex items-center justify-between">
              <label className="text-xs font-headline font-extrabold uppercase tracking-wider text-gs-text flex items-center gap-1.5">
                <span className="w-2 h-2 bg-gs-error-bg" />
                Public Share Link
              </label>
              <span className="text-[10px] font-headline font-bold uppercase text-gs-text-2">
                {generatedLink ? 'Created by node' : 'Create before sharing'}
              </span>
            </div>
            <div className="flex flex-col sm:flex-row items-stretch gap-2">
              <div className="relative flex-1">
                <input
                  readOnly
                  aria-label="Confirmed share link"
                  placeholder="Create a share link first"
                  value={generatedLink}
                  className="w-full bg-gs-surface border-2 border-gs-border py-2 px-3 font-mono text-xs text-gs-text select-all focus:outline-none"
                  type="text"
                />
              </div>
              <button
                onClick={handleCopy}
                disabled={!generatedLink || isGenerating}
                className="flex items-center justify-center gap-1.5 px-4 py-2 bg-gs-primary text-gs-on-primary border-2 border-gs-border font-headline font-bold text-xs uppercase tracking-wider hover:bg-gs-text hover:text-gs-bg transition-all shrink-0"
              >
                <span className="material-symbols-outlined text-[16px]">
                  {copied ? 'check' : 'content_copy'}
                </span>
                <span>{copied ? 'Copied!' : 'Copy Link'}</span>
              </button>
            </div>
          </div>

          {/* Peer Permission Role Selector */}
          <fieldset disabled={isGenerating} className="contents">
          <div className="flex flex-col gap-2.5">
            <span className="text-xs font-headline font-extrabold uppercase tracking-wider text-gs-text flex items-center gap-1.5">
              <span className="w-2 h-2 bg-gs-text" />
              Peer Permission Role
            </span>
            <div className="grid grid-cols-1 sm:grid-cols-2 gap-3">
              {/* Viewer */}
              <button type="button" aria-pressed={role === 'VIEWER'}
                onClick={() => { invalidate(); setRole('VIEWER'); }}
                className={`cursor-pointer relative p-3 border-2 border-gs-border flex flex-col justify-between transition-all select-none ${
                  role === 'VIEWER'
                    ? 'bg-gs-primary-subtle text-gs-primary-text '
                    : 'bg-gs-surface hover:bg-gs-surface-2 '
                }`}
              >
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <span className="font-headline font-black text-xs uppercase flex items-center gap-1 tracking-tight">
                      👀 Viewer
                    </span>
                    <div className="w-4 h-4 rounded-full border-2 border-gs-border bg-gs-surface flex items-center justify-center">
                      {role === 'VIEWER' && <span className="w-2 h-2 rounded-full bg-gs-text block" />}
                    </div>
                  </div>
                  <p className="text-[11px] font-body text-gs-text-2 leading-snug">
                    Can view and download files. Cannot delete, modify, or upload.
                  </p>
                </div>
                <span className="mt-3 text-[9px] font-mono uppercase font-bold tracking-widest text-gs-text-2">
                  READ-ONLY
                </span>
              </button>

              {/* Contributor / Editor */}
              <button type="button" disabled={!item.isDirectory} aria-pressed={role === 'EDITOR'}
                onClick={() => { invalidate(); setRole('EDITOR'); }}
                className={`cursor-pointer relative p-3 border-2 border-gs-border flex flex-col justify-between transition-all select-none ${
                  role === 'EDITOR'
                    ? 'bg-gs-primary-subtle text-gs-primary-text '
                    : 'bg-gs-surface hover:bg-gs-surface-2 '
                }`}
              >
                <div>
                  <div className="flex items-center justify-between mb-1.5">
                    <span className="font-headline font-bold text-xs uppercase flex items-center gap-1 tracking-tight">
                      ✍️ Contributor
                    </span>
                    <div className="w-4 h-4 rounded-full border-2 border-gs-border bg-gs-surface flex items-center justify-center">
                      {role === 'EDITOR' && <span className="w-2 h-2 rounded-full bg-gs-text block" />}
                    </div>
                  </div>
                  <p className="text-[11px] font-body text-gs-text-2 leading-snug">
                    Can add new files into this folder. Cannot delete or change existing items.
                  </p>
                </div>
                <span className="mt-3 text-[9px] font-mono uppercase font-bold tracking-widest text-gs-text-2">
                  APPEND-ONLY
                </span>
              </button>
            </div>
          </div>

          {/* Security & Expiry Settings */}
          <div className="border-2 border-gs-border bg-gs-bg p-4 flex flex-col gap-4">
            <div className="flex items-center justify-between border-b border-gs-border pb-2">
              <span className="font-headline font-extrabold text-xs uppercase tracking-wider text-gs-text flex items-center gap-1.5">
                <span className="material-symbols-outlined text-[16px] text-gs-primary-text">lock</span>
                Security &amp; Expiry Constraints
              </span>
              <span className="text-[10px] font-headline font-bold uppercase text-gs-primary-text">
                {generatedLink ? 'Confirmed by node' : 'Requested settings'}
              </span>
            </div>
            <div className="grid grid-cols-1 md:grid-cols-2 gap-4">
              {/* Expiry */}
              <div className="flex flex-col gap-1.5">
                <label htmlFor="share-expiry" className="text-[11px] font-headline font-bold uppercase text-gs-text">
                  Link Expiration
                </label>
                <div className="relative">
                  <select
                    id="share-expiry"
                    value={expiry}
                    onChange={(e) => { invalidate(); setExpiry(e.target.value); }}
                    className="w-full bg-gs-surface border-2 border-gs-border py-2 pl-3 pr-8 font-body text-xs text-gs-text appearance-none focus:outline-none cursor-pointer"
                  >
                    <option value="24h">24 Hours</option>
                    <option value="1h">1 Hour</option>
                    <option value="7d">7 Days</option>
                  </select>
                  <span className="material-symbols-outlined absolute right-2.5 top-2.5 pointer-events-none text-[18px]">
                    expand_more
                  </span>
                </div>
              </div>

              {/* Password */}
              <div className="flex flex-col gap-1.5">
                <div className="flex items-center justify-between">
                  <label htmlFor="pass-check" className="text-[11px] font-headline font-bold uppercase text-gs-text flex items-center gap-1.5 cursor-pointer">
                    Require Password
                  </label>
                  <input
                    id="pass-check"
                    checked={requirePassword}
                    onChange={(e) => { invalidate(); setRequirePassword(e.target.checked); setPasskey(''); }}
                    className="w-4 h-4 border-2 border-gs-border accent-gs-primary cursor-pointer"
                    type="checkbox"
                  />
                </div>
                <div className="relative">
                  <input
                    disabled={!requirePassword}
                    value={passkey}
                    onChange={(e) => { invalidate(); setPasskey(e.target.value); }}
                    placeholder="Enter access passkey"
                    className="w-full bg-gs-surface border-2 border-gs-border py-2 pl-3 pr-8 font-mono text-xs text-gs-text focus:outline-none disabled:opacity-50"
                    type="password"
                    maxLength={1024}
                    autoComplete="new-password"
                    aria-label="New share password"
                  />
                  <span className="material-symbols-outlined absolute right-2.5 top-2.5 text-[16px] text-gs-text-2">
                    key
                  </span>
                </div>
              </div>
            </div>
          </div>
          </fieldset>
        </div>

        {/* Modal Footer */}
        <div className="bg-gs-surface-3 px-6 py-4 border-t-2 border-gs-border flex items-center justify-between gap-3">
          <div className="hidden sm:flex items-center gap-1 text-[11px] font-mono text-gs-text-2 uppercase">
            <span className="material-symbols-outlined text-[15px] text-gs-text">verified_user</span>
            {generatedLink ? 'Share link confirmed' : 'Awaiting node confirmation'}
          </div>
          <div className="flex items-center gap-3 w-full sm:w-auto justify-end">
            <button
              onClick={onClose}
              className="w-1/2 sm:w-auto px-5 py-2.5 bg-gs-surface text-gs-text border-2 border-gs-border font-headline text-xs font-bold uppercase tracking-wider hover:bg-gs-surface-2 transition-all"
            >
              Close
            </button>
            <button
              onClick={handleGenerate}
              aria-label="Create Share Link"
              disabled={isGenerating}
              className="w-1/2 sm:w-auto flex items-center justify-center gap-2 px-6 py-2.5 bg-gs-text text-gs-bg border-2 border-gs-border font-headline text-xs font-extrabold uppercase tracking-wider hover:bg-gs-primary hover:text-gs-on-primary transition-all"
            >
              <span className="material-symbols-outlined text-[18px]">vpn_key</span>
              <span>{isGenerating ? 'Generating...' : 'Create Share Link'}</span>
            </button>
          </div>
        </div>
      </div>
    </div>
  );
};
