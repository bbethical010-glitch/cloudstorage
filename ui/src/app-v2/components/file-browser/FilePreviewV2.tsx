import React, { useEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { AppIcon } from '../ui/AppIcon';
import { formatSize } from '../../lib/formatSize';
import { loadPreviewBlob, mediaStreamUrl, PREVIEW_LIMITS, previewPicture, previewText, previewTypeFor, streamsInPlace, type PreviewType } from '../../lib/filePreview';
import { getVaultKey } from '../../../app/lib/crypto';
import { canonicalPath } from '../../../app/lib/offline/OfflineContext';
import type { FileNode } from '../../../app/components/web/console/types';

type ConsoleRequest = (path: string, init?: RequestInit) => Promise<Response>;

type PreviewState =
  | { status: 'none' }
  | { status: 'ask'; reason: string }
  | { status: 'loading'; bytes: number }
  | { status: 'ready'; url: string; text?: undefined }
  | { status: 'text'; text: string }
  | { status: 'problem'; message: string };

interface FilePreviewV2Props {
  file: FileNode;
  request: ConsoleRequest;
  nodeId: string;
}

function inVault(path: string): boolean {
  try { return canonicalPath(path).split('/').includes('SecureVault'); } catch { return false; }
}

/** Shows a file from the phone: pictures, PDFs and text load here; video and audio stream. Opens full window on request. */
export const FilePreviewV2: React.FC<FilePreviewV2Props> = ({ file, request, nodeId }) => {
  const type = file.isDirectory ? null : previewTypeFor(file.name);
  const vault = inVault(file.path);
  const [state, setState] = useState<PreviewState>({ status: 'none' });
  const [expanded, setExpanded] = useState(false);
  const [attempt, setAttempt] = useState(0);
  const allowLarge = useRef(false);

  useEffect(() => {
    setExpanded(false);
    allowLarge.current = false;
  }, [file.path]);

  useEffect(() => {
    if (!type) { setState({ status: 'none' }); return; }
    const controller = new AbortController();
    let objectUrl: string | null = null;
    const load = async () => {
      if (streamsInPlace(type, vault)) {
        setState({ status: 'loading', bytes: 0 });
        const url = await mediaStreamUrl(file.path, nodeId, request, controller.signal);
        if (!controller.signal.aborted) setState({ status: 'ready', url });
        return;
      }
      const limit = PREVIEW_LIMITS[type.kind];
      if (file.size > limit) {
        setState({ status: 'problem', message: `This file is ${formatSize(file.size)}. Previews here go up to ${formatSize(limit)}, so download it to open it.` });
        return;
      }
      // Big vault videos and songs load only when asked: the whole file has to arrive before it can be decrypted.
      if (vault && (type.kind === 'video' || type.kind === 'audio') && !allowLarge.current) {
        setState({ status: 'ask', reason: `This ${type.kind === 'video' ? 'video' : 'recording'} is locked in SecureVault, so all ${formatSize(file.size)} load first.` });
        return;
      }
      const key = vault ? await getVaultKey() : null;
      if (vault && !key) { setState({ status: 'problem', message: 'Unlock SecureVault to preview this file.' }); return; }
      setState({ status: 'loading', bytes: 0 });
      const blob = await loadPreviewBlob({ path: file.path, name: file.name, size: file.size, sha256: file.sha256 }, type, request, {
        signal: controller.signal,
        vaultKey: key,
        onProgress: bytes => { if (!controller.signal.aborted) setState({ status: 'loading', bytes }); },
      });
      if (controller.signal.aborted) return;
      if (type.kind === 'text') {
        const text = await previewText(blob);
        if (controller.signal.aborted) return;
        setState(text === null ? { status: 'problem', message: "This file doesn't look like text, so it can't be shown here." } : { status: 'text', text });
        return;
      }
      const shown = type.kind === 'image' ? await previewPicture(file, blob, request, vault, controller.signal) : blob;
      if (controller.signal.aborted) return;
      objectUrl = URL.createObjectURL(shown);
      setState({ status: 'ready', url: objectUrl });
    };
    load().catch(error => {
      if (controller.signal.aborted) return;
      setState({ status: 'problem', message: error instanceof Error ? error.message : "Couldn't load the preview." });
    });
    return () => {
      controller.abort();
      if (objectUrl) URL.revokeObjectURL(objectUrl);
    };
    // `type` is derived from file.name; re-run on a new file or a retry.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [file.path, file.name, file.size, file.sha256, vault, nodeId, request, attempt]);

  useEffect(() => {
    if (!expanded) return;
    const onKey = (event: KeyboardEvent) => { if (event.key === 'Escape') setExpanded(false); };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [expanded]);

  if (!type) {
    return (
      <div className="flex h-full w-full flex-col items-center justify-center gap-2 bg-gs-surface-2 text-gs-text-2">
        <AppIcon name={file.isDirectory ? 'folder' : 'file-text'} size={56} />
        <span className="font-headline text-sm font-semibold">{file.isDirectory ? 'Folder' : 'No preview for this kind of file'}</span>
      </div>
    );
  }

  const tall = type.kind === 'pdf' || type.kind === 'text';
  const body = <PreviewBody type={type} state={state} file={file} expanded={expanded}
    onLoadAnyway={() => { allowLarge.current = true; setAttempt(n => n + 1); }}
    onRetry={() => setAttempt(n => n + 1)}
    onUnplayable={message => setState({ status: 'problem', message })} />;
  const canExpand = state.status === 'ready' || state.status === 'text';

  if (expanded) {
    // Rendered at the page's top level: the details panel's blur would otherwise keep it inside the panel.
    return createPortal(
      <div role="dialog" aria-modal="true" aria-label={`Preview of ${file.name}`} className="gs-fade-in fixed inset-0 z-[70] flex flex-col bg-gs-bg p-4 md:p-8">
        <div className="mb-3 flex items-center justify-between gap-3 text-gs-text">
          <span className="min-w-0 truncate font-headline text-lg font-semibold">{file.name}</span>
          <button type="button" onClick={() => setExpanded(false)} aria-label="Close full-window preview"
            className="flex h-9 w-9 shrink-0 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text hover:bg-gs-surface-2">
            <AppIcon name="x" size={18} />
          </button>
        </div>
        <div className="min-h-0 flex-1 overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface-2">{body}</div>
      </div>,
      document.body,
    );
  }

  return (
    <div className="relative">
      <div className={`relative w-full overflow-hidden rounded-gs-card border-2 border-gs-outline bg-gs-surface-2 ${tall ? 'h-[22rem]' : 'aspect-video'}`} data-testid="file-preview">
        {body}
      </div>
      {canExpand && (
        <button type="button" onClick={() => setExpanded(true)} aria-label="Open preview full window" title="Open full window"
          className="absolute right-2 top-2 flex h-9 w-9 items-center justify-center rounded-gs-button border-2 border-gs-outline bg-gs-surface text-gs-text hover:bg-gs-surface-2">
          <AppIcon name="maximize-2" size={16} />
        </button>
      )}
    </div>
  );
};

const PreviewBody: React.FC<{
  type: PreviewType;
  state: PreviewState;
  file: FileNode;
  expanded: boolean;
  onLoadAnyway: () => void;
  onRetry: () => void;
  onUnplayable: (message: string) => void;
}> = ({ type, state, file, expanded, onLoadAnyway, onRetry, onUnplayable }) => {
  if (state.status === 'loading') {
    const pct = file.size > 0 && state.bytes > 0 ? Math.min(99, Math.floor(state.bytes * 100 / file.size)) : null;
    return (
      <div className="flex h-full w-full flex-col items-center justify-center gap-2 text-gs-text-2" role="status">
        <AppIcon name="loader-circle" size={28} className="animate-spin" />
        <span className="text-xs">Loading preview{pct === null ? '…' : ` · ${pct}%`}</span>
      </div>
    );
  }
  if (state.status === 'ask') {
    return (
      <div className="flex h-full w-full flex-col items-center justify-center gap-3 p-6 text-center text-gs-text-2">
        <AppIcon name={type.kind === 'video' ? 'film' : 'audio-lines'} size={40} />
        <span className="max-w-sm text-xs">{state.reason}</span>
        <button type="button" onClick={onLoadAnyway} className="rounded-gs-button border-2 border-gs-outline bg-gs-surface px-3 py-1.5 text-sm font-semibold text-gs-text hover:bg-gs-surface-2">
          Load preview
        </button>
      </div>
    );
  }
  if (state.status === 'problem') {
    return (
      <div className="flex h-full w-full flex-col items-center justify-center gap-3 p-6 text-center text-gs-text-2" role="status">
        <AppIcon name="eye-off" size={32} />
        <span className="max-w-sm text-xs">{state.message}</span>
        <button type="button" onClick={onRetry} className="text-xs font-semibold text-gs-text underline">Try again</button>
      </div>
    );
  }
  if (state.status === 'text') {
    return (
      <pre className={`h-full w-full overflow-auto whitespace-pre-wrap break-words bg-gs-surface p-4 font-mono text-xs text-gs-text`}>
        {state.text || '(This file is empty.)'}
      </pre>
    );
  }
  if (state.status !== 'ready') return null;
  const cantShow = (what: string) => () => onUnplayable(`This browser can't ${what} this file. Download it to open it.`);
  switch (type.kind) {
    case 'image':
      return <img src={state.url} alt={file.name} referrerPolicy="no-referrer" onError={cantShow('show')}
        className="h-full w-full object-contain" />;
    case 'video':
      return <video src={state.url} controls preload="metadata" playsInline onError={cantShow('play')}
        className="h-full w-full bg-black object-contain" aria-label={`Video: ${file.name}`} />;
    case 'audio':
      return (
        <div className="flex h-full w-full flex-col items-center justify-center gap-4 p-6">
          <AppIcon name="audio-lines" size={44} className="text-gs-text-2" />
          <audio src={state.url} controls preload="metadata" onError={cantShow('play')} className="w-full max-w-md" aria-label={`Audio: ${file.name}`} />
        </div>
      );
    case 'pdf':
      // A Blob typed application/pdf (never the phone's own type), so the browser's PDF viewer shows it.
      return <iframe src={state.url} title={`Preview of ${file.name}`} className="h-full w-full border-0 bg-white" />;
    default:
      return null;
  }
};
