import React, { useEffect, useRef, useState } from 'react';
import { AppIcon } from '../../components/ui/AppIcon';
import { Button } from '../../components/ui/controls';
import { FileTile } from '../../components/ui/FileTile';
import { fieldClass, ModalError, ModalFrame } from '../../components/ui/overlays';
import type { FileNode } from '../../../app/components/web/console/types';
import { ShareApiError, validateShareUrl, type CreateShareParams } from '../../lib/shareApi';
import { formatSize } from '../../lib/formatSize';

const roleCard = (selected: boolean) => `flex flex-col gap-1 rounded-gs-card border-2 border-gs-outline p-3.5 text-left transition-colors focus-visible:outline-2 focus-visible:outline-offset-2 focus-visible:outline-gs-focus disabled:cursor-not-allowed disabled:border-dashed disabled:border-gs-border-strong disabled:bg-gs-surface-3 disabled:text-gs-text-disabled ${
  selected ? 'bg-gs-secondary text-gs-on-secondary' : 'bg-gs-surface text-gs-text hover:bg-gs-surface-2'}`;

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
      if (action === revision.current) setError(failure instanceof ShareApiError ? failure.message : "Couldn't create this link. Try again.");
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
      if (action === revision.current) setError("Couldn't copy the link. Select it and copy it yourself.");
    }
  };

  return (
    <ModalFrame title="Share" titleId="share-dialog-title" icon="share-2" closeLabel="Close share dialog" onClose={onClose} size="xl">
      <div className="flex flex-col gap-5 px-6 pt-4 pb-6">
        {error && <ModalError>{error}</ModalError>}
        <div className="flex items-center gap-3 rounded-gs-input bg-gs-surface-2 p-3">
          <FileTile name={item.name} isDirectory={item.isDirectory} size="lg" />
          <div className="min-w-0">
            <h3 className="truncate text-base font-semibold text-gs-text">{item.name}</h3>
            <p className="truncate text-[13px] text-gs-text-2">{item.size ? formatSize(item.size) : 'Folder'} · {item.path}</p>
          </div>
        </div>

        <fieldset disabled={isGenerating} className="contents">
          <div className="flex flex-col gap-2">
            <span className="font-headline text-sm font-semibold text-gs-text">What can people do?</span>
            <div className="grid grid-cols-1 gap-3 sm:grid-cols-2">
            <button
              type="button"
              aria-pressed={role === 'VIEWER'}
              onClick={() => { invalidate(); setRole('VIEWER'); }}
              className={roleCard(role === 'VIEWER')}
            >
              <span className="flex items-center justify-between gap-2 text-base font-semibold">
                Viewer
                {role === 'VIEWER' && <AppIcon name="check" size={18} strokeWidth={3} />}
              </span>
              <span className="font-body text-[13px] leading-[18px]">Look at and download files. Nothing can be added, changed or deleted.</span>
              <span className="mt-1 text-[13px] font-semibold">Look only</span>
            </button>
            <button
              type="button"
              disabled={!item.isDirectory} aria-pressed={role === 'EDITOR'}
              onClick={() => { invalidate(); setRole('EDITOR'); }}
              className={roleCard(role === 'EDITOR')}
            >
              <span className="flex items-center justify-between gap-2 text-base font-semibold">
                Contributor
                {role === 'EDITOR' && <AppIcon name="check" size={18} strokeWidth={3} />}
              </span>
              <span className="font-body text-[13px] leading-[18px]">Also add new files to this folder. Nothing already there can be changed or deleted.</span>
              <span className="mt-1 text-[13px] font-semibold">Look and add</span>
            </button>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 md:grid-cols-2">
            <div className="flex flex-col gap-1.5">
              <label htmlFor="share-expiry" className="flex min-h-6 items-center font-headline text-sm font-semibold text-gs-text">Link works for</label>
              <div className="relative">
                <select id="share-expiry" value={expiry} onChange={(e) => { invalidate(); setExpiry(e.target.value); }} className={`${fieldClass} cursor-pointer appearance-none pr-9`}>
                  <option value="24h">1 day</option>
                  <option value="1h">1 hour</option>
                  <option value="7d">7 days</option>
                </select>
                <AppIcon name="chevron-down" size={18} className="pointer-events-none absolute top-3 right-3 text-gs-text" />
              </div>
            </div>
            <div className="flex flex-col gap-1.5">
              <div className="flex min-h-6 items-center justify-between">
                <label htmlFor="pass-check" className="cursor-pointer font-headline text-sm font-semibold text-gs-text">Require a password</label>
                <input
                  id="pass-check"
                  checked={requirePassword}
                  onChange={(e) => { invalidate(); setRequirePassword(e.target.checked); setPasskey(''); }}
                  className="h-[18px] w-[18px] cursor-pointer accent-gs-primary"
                  type="checkbox"
                />
              </div>
              <input
                disabled={!requirePassword}
                value={passkey}
                onChange={(e) => { invalidate(); setPasskey(e.target.value); }}
                placeholder="At least 8 characters"
                className={fieldClass}
                type="password"
                maxLength={1024}
                autoComplete="new-password"
                aria-label="New share password"
              />
            </div>
          </div>
        </fieldset>

        <div className="flex flex-col gap-1.5">
          <div className="flex items-center justify-between font-headline text-sm font-semibold text-gs-text">
            <span>Link</span>
            <span className="font-body text-xs font-normal text-gs-text-2">{generatedLink ? 'Ready' : 'Not made yet'}</span>
          </div>
          <div className="flex flex-col gap-2 sm:flex-row">
            <input readOnly aria-label="Confirmed share link" placeholder="Create a share link first" value={generatedLink} className={`${fieldClass} select-all`} type="text" />
            <Button icon={copied ? 'check' : 'copy'} onClick={handleCopy} disabled={!generatedLink || isGenerating}>{copied ? 'Copied' : 'Copy link'}</Button>
          </div>
        </div>

        <div className="flex flex-wrap items-center justify-between gap-3">
          <p className="text-[13px] text-gs-text-2">{generatedLink ? 'Link ready' : 'Your phone confirms the link when you create it'}</p>
          <div className="ml-auto flex items-center gap-3 pr-[3px]">
            <Button onClick={onClose}>Close</Button>
            <Button variant="primary" icon="link" onClick={handleGenerate} aria-label="Create link" disabled={isGenerating}>{isGenerating ? 'Creating…' : 'Create link'}</Button>
          </div>
        </div>
      </div>
    </ModalFrame>
  );
};
