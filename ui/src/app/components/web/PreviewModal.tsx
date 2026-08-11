import { useState, useEffect, useCallback, useMemo, useRef } from "react";
import { motion, AnimatePresence } from "motion/react";
import {
  ArrowLeft,
  ChevronUp,
  Download,
  FileEdit,
  Share2,
  Move,
  Trash2,
  HardDrive,
  Eye,
  AlertCircle,
  FileQuestion,
  ExternalLink,
  RotateCw
} from "lucide-react";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";
import { toast } from "sonner";
import { consoleFetch } from "../../lib/apiUtils";
import {
  fetchFileBlob,
  SUPPORTED_PREVIEW_TYPES,
  MIME_MAP,
  type FileNode
} from "./PreviewManager";

interface PreviewModalProps {
  selectedFile: FileNode | null;
  currentPath: string;
  apiFetch: (endpoint: string, options?: RequestInit) => Promise<any>;
  onClose: () => void;
  onRename: (file: FileNode) => void;
  onShare: (file: FileNode) => void;
  onMove: (file: FileNode) => void;
  onDelete: (file: FileNode) => void;
  formatSize: (bytes: number | undefined) => string;
  formatDate: (ms: number | undefined) => string;
  getFileIcon: (fileName: string, isDirectory: boolean, className?: string) => React.ReactNode;
  /** Optional: pass the current connection mode to optimize video streaming */
  connectionMode?: "p2p" | "relay" | "local";
  /** Optional: for building authenticated direct download URLs in relay mode */
  getAuthenticatedUrl?: (path: string) => string;
  userRole?: string;
  /** Optional: for fetching file blob via P2P stream */
  getP2pBlob?: (path: string, fileName: string) => Promise<Blob | null>;
}

// ─── MIME Detection Helpers ────────────────────────────────────────────────────

const IMAGE_EXTENSIONS = new Set(['png', 'jpg', 'jpeg', 'gif', 'webp', 'svg', 'bmp', 'ico']);
const VIDEO_EXTENSIONS = new Set(['mp4', 'webm', 'mov', 'avi', 'mkv']);
const AUDIO_EXTENSIONS = new Set(['mp3', 'wav', 'ogg', 'flac', 'aac']);
const TEXT_EXTENSIONS = new Set(['txt', 'md', 'json', 'log', 'csv', 'yaml', 'yml', 'toml']);
const CODE_EXTENSIONS = new Set(['js', 'ts', 'tsx', 'jsx', 'py', 'java', 'kt', 'go', 'rs', 'c', 'cpp', 'h', 'css', 'scss', 'html', 'htm', 'xml']);
const PDF_EXTENSIONS = new Set(['pdf']);

type PreviewCategory = 'image' | 'video' | 'audio' | 'text' | 'code' | 'pdf' | 'unsupported';

function getPreviewCategory(ext: string, mimeType = ''): PreviewCategory {
  if (mimeType.startsWith('image/')) return 'image';
  if (mimeType.startsWith('video/')) return 'video';
  if (mimeType.startsWith('audio/')) return 'audio';
  if (mimeType === 'application/pdf') return 'pdf';
  if (mimeType.startsWith('text/')) return 'text';

  if (IMAGE_EXTENSIONS.has(ext)) return 'image';
  if (VIDEO_EXTENSIONS.has(ext)) return 'video';
  if (AUDIO_EXTENSIONS.has(ext)) return 'audio';
  if (TEXT_EXTENSIONS.has(ext)) return 'text';
  if (CODE_EXTENSIONS.has(ext)) return 'code';
  if (PDF_EXTENSIONS.has(ext)) return 'pdf';
  return 'unsupported';
}

// ─── Constants ─────────────────────────────────────────────────────────────────

const FETCH_TIMEOUT_MS = 10_000;
const MAX_RETRIES = 2;
const SMALL_VIDEO_THRESHOLD = 50 * 1024 * 1024; // 50 MB

// ─── Sub-components ────────────────────────────────────────────────────────────

const SquareLoader = ({ size = "md", color = "var(--esc-primary)" }: { size?: "sm" | "md" | "lg", color?: string }) => {
  const scale = size === "sm" ? 0.3 : size === "lg" ? 1.2 : 0.8;
  return (
    <div className="premium-loader" style={{ transform: `rotate(45deg) scale(${scale})`, opacity: 0.8 }}>
      {[0, 1, 2, 3, 4, 5, 6, 7].map((i) => (
        <div key={i} className="loader-square" style={{ backgroundColor: color }} />
      ))}
    </div>
  );
};

function escapeHtml(value: string): string {
  return value
    .replace(/&/g, "&amp;")
    .replace(/</g, "&lt;")
    .replace(/>/g, "&gt;")
    .replace(/"/g, "&quot;");
}

function highlightCode(value: string): string {
  return escapeHtml(value)
    .replace(/(\/\/.*$)/gm, '<span class="token-comment">$1</span>')
    .replace(/(".*?"|'.*?')/g, '<span class="token-string">$1</span>')
    .replace(/\b(\d+(\.\d+)?)\b/g, '<span class="token-number">$1</span>')
    .replace(
      /\b(const|let|var|function|return|class|if|else|for|while|switch|case|break|import|export|default|async|await|try|catch|new|extends|interface|type|enum|public|private|protected|static|void|true|false|null|undefined)\b/g,
      '<span class="token-keyword">$1</span>'
    );
}

/** Format bytes to human-readable string */
function humanSize(bytes: number): string {
  if (!bytes || bytes <= 0) return '';
  const k = 1024;
  const sizes = ['B', 'KB', 'MB', 'GB'];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return `${(bytes / Math.pow(k, i)).toFixed(1)} ${sizes[i]}`;
}

/**
 * Sub-component for rendering text-based previews.
 */
function PreviewText({ contentUrl }: { contentUrl: string }) {
  const [text, setText] = useState<string>("Loading content...");

  useEffect(() => {
    consoleFetch(contentUrl)
      .then(res => res.text())
      .then(setText)
      .catch(() => setText("Failed to load text preview."));
  }, [contentUrl]);

  return <pre className="esc-code-view whitespace-pre-wrap" dangerouslySetInnerHTML={{ __html: highlightCode(text) }} />;
}

// ─── Main Component ────────────────────────────────────────────────────────────

export function PreviewModal({
  selectedFile,
  currentPath,
  apiFetch,
  onClose,
  onRename,
  onShare,
  onMove,
  onDelete,
  formatSize,
  formatDate,
  getFileIcon,
  connectionMode = "relay",
  getAuthenticatedUrl,
  userRole = 'VIEWER',
  getP2pBlob,
}: PreviewModalProps) {
  const getAuthUrlRef = useRef(getAuthenticatedUrl);
  useEffect(() => { getAuthUrlRef.current = getAuthenticatedUrl; }, [getAuthenticatedUrl]);

  const [objectUrl, setObjectUrl] = useState<string | null>(null);
  const [isLoading, setIsLoading] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const [directStreamUrl, setDirectStreamUrl] = useState<string | null>(null);
  const [retryCount, setRetryCount] = useState(0);

  const ext = selectedFile?.name.split('.').pop()?.toLowerCase() || '';
  const mimeType = selectedFile?.mimeType || '';
  const category = useMemo(() => getPreviewCategory(ext, mimeType), [ext, mimeType]);
  const isSupported = SUPPORTED_PREVIEW_TYPES.includes(ext) || category !== 'unsupported';
  const canRename = userRole === 'EDITOR' || userRole === 'MANAGER' || userRole === 'OWNER';
  const canDelete = userRole === 'MANAGER' || userRole === 'OWNER';

  const buildFileContentEndpoint = useCallback((file: FileNode) => {
    const queryParams = new URLSearchParams({
      path: file.path || file.name,
    });
    return `/api/file-content?${queryParams.toString()}`;
  }, []);

  // Use direct browser URLs in HTTP modes so native media elements can stream/range-seek.
  const shouldDirectStream = useMemo(() => {
    if (category === 'unsupported') return false;
    return connectionMode === 'relay' || connectionMode === 'local';
  }, [category, connectionMode]);

  /**
   * Fetch with timeout and retry logic.
   * Returns a Blob or null. Throws on unrecoverable failure.
   */
  const fetchWithRetry = useCallback(async (
    file: FileNode,
    signal: AbortSignal
  ): Promise<Blob | null> => {
    let lastError: Error | null = null;

    for (let attempt = 0; attempt <= MAX_RETRIES; attempt++) {
      if (signal.aborted) return null;

      // Exponential backoff on retries (0ms, 1s, 2s)
      if (attempt > 0) {
        await new Promise(r => setTimeout(r, attempt * 1000));
        if (signal.aborted) return null;
      }

      try {
        // Create a per-attempt timeout
        const timeoutController = new AbortController();
        const timeoutId = setTimeout(() => timeoutController.abort(), FETCH_TIMEOUT_MS);

        // Race between the fetch and the component unmount signal
        const raceAbort = () => {
          timeoutController.abort();
          clearTimeout(timeoutId);
        };
        signal.addEventListener('abort', raceAbort, { once: true });

        let blob: Blob | null = null;

        try {
          if (connectionMode === 'p2p' && getP2pBlob) {
            let endpoint = buildFileContentEndpoint(file);
            const token = sessionStorage.getItem("cloud_storage_token") ||
              sessionStorage.getItem("cloud_storage_android_token") ||
              sessionStorage.getItem('node_session_token') || '';
            endpoint = `${endpoint}&token=${encodeURIComponent(token)}`;
            blob = await getP2pBlob(`${endpoint}&download=true`, file.name);
          } else {
            blob = await fetchFileBlob(file, apiFetch);
          }
        } finally {
          clearTimeout(timeoutId);
          signal.removeEventListener('abort', raceAbort);
        }

        if (blob) return blob;
      } catch (err: any) {
        lastError = err;
        if (err.name === 'AbortError') {
          // Timeout — will retry
          console.warn(`[PreviewModal] Fetch attempt ${attempt + 1} timed out for ${file.name}`);
          continue;
        }
        // Non-timeout error — don't retry
        throw err;
      }
    }

    // All retries exhausted
    throw lastError || new Error('Preview fetch timed out after multiple attempts.');
  }, [apiFetch, buildFileContentEndpoint, connectionMode, getP2pBlob]);

  // Manual retry trigger
  const triggerRetry = useCallback(() => {
    setRetryCount(c => c + 1);
    setError(null);
  }, []);

  useEffect(() => {
    if (!selectedFile || selectedFile.isDirectory) {
      setObjectUrl(null);
      setDirectStreamUrl(null);
      setError(null);
      return;
    }

    // ─── DIRECT STREAMING BYPASS (Backend Media Tokens) ─────────────────
    // For videos, audio, and images in relay/local mode, fetch a secure token.
    if (shouldDirectStream && (category === 'video' || category === 'audio' || category === 'image')) {
      let isSubscribed = true;
      const loadStream = async () => {
        setIsLoading(true);
        setError(null);
        try {
          const pathParam = encodeURIComponent(selectedFile.path || selectedFile.name);
          const res = await apiFetch(`/api/media/token?path=${pathParam}`);
          if (!isSubscribed) return;
          
          if (res.ok) {
            const data = await (res as Response).json();
            // Build the endpoint using the secure token rather than the session token
            const endpoint = `/api/file-content?path=${encodeURIComponent(data.path)}&token=${encodeURIComponent(data.token)}`;
            
            if (getAuthUrlRef.current) {
              setDirectStreamUrl(getAuthUrlRef.current(endpoint));
            } else {
              setDirectStreamUrl(endpoint);
            }
          } else {
            setError("Failed to obtain secure media token.");
          }
        } catch (err: any) {
          if (isSubscribed) setError("Failed to stream media: " + err.message);
        } finally {
          if (isSubscribed) setIsLoading(false);
        }
      };

      void loadStream();
      setObjectUrl(null);
      return () => {
        isSubscribed = false;
      };
    }

    // ─── BLOB FETCH for images, PDFs, text, etc. ───────────────────────
    if (!isSupported) {
      setObjectUrl(null);
      setDirectStreamUrl(null);
      setError(null);
      return;
    }

    const abortController = new AbortController();
    let currentUrl: string | null = null;

    const loadPreview = async () => {
      setIsLoading(true);
      setError(null);
      setDirectStreamUrl(null);

      try {
        const blob = await fetchWithRetry(selectedFile, abortController.signal);

        if (!abortController.signal.aborted && blob) {
          const url = URL.createObjectURL(blob);
          currentUrl = url;
          setObjectUrl(url);
        } else if (!abortController.signal.aborted && !blob) {
          setError("Failed to generate preview. The file may be unavailable.");
        }
      } catch (err: any) {
        if (!abortController.signal.aborted) {
          if (err.name === 'AbortError') {
            setError("Preview timed out. The device may be slow or offline.");
          } else {
            setError(err.message || "Failed to load preview. Device might be offline.");
          }
        }
      } finally {
        if (!abortController.signal.aborted) {
          setIsLoading(false);
        }
      }
    };

    void loadPreview();

    return () => {
      abortController.abort();
      if (currentUrl) {
        URL.revokeObjectURL(currentUrl);
      }
    };
  }, [selectedFile, isSupported, shouldDirectStream, category, buildFileContentEndpoint, fetchWithRetry, retryCount]);

  // The effective URL for rendering (either a blob URL or a direct stream URL)
  const previewUrl = directStreamUrl || objectUrl;

  const handleDownload = useCallback(() => {
    if (!selectedFile) return;

    if (objectUrl) {
      const a = document.createElement('a');
      a.href = objectUrl;
      a.download = selectedFile.name;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
      toast.success("Download started (from preview cache)");
    } else {
      toast.info("Preparing direct download...");
      let downloadUrl = selectedFile.isDirectory
        ? `/api/download-folder?path=${encodeURIComponent(selectedFile.path || selectedFile.originalName || selectedFile.name)}`
        : `${buildFileContentEndpoint(selectedFile)}&download=true`;
      if (getAuthUrlRef.current) {
        downloadUrl = getAuthUrlRef.current(downloadUrl);
      } else {
        const token = sessionStorage.getItem("cloud_storage_token") ||
          sessionStorage.getItem("cloud_storage_android_token") ||
          sessionStorage.getItem('node_session_token') || '';
        downloadUrl += `${downloadUrl.includes('?') ? '&' : '?'}token=${encodeURIComponent(token)}`;
      }
      const a = document.createElement('a');
      a.href = downloadUrl;
      a.download = selectedFile.isDirectory ? `${selectedFile.name}.zip` : selectedFile.name;
      document.body.appendChild(a);
      a.click();
      document.body.removeChild(a);
    }
  }, [selectedFile, objectUrl, buildFileContentEndpoint]);

  // ─── Render the preview content based on MIME category ───────────────

  const renderPreviewContent = () => {
    if (isLoading) {
      return (
        <div className="flex flex-col items-center gap-4">
          <SquareLoader size="lg" color="var(--esc-primary)" />
          <div className="flex flex-col items-center gap-1">
            <p className="text-[10px] font-bold text-[var(--esc-muted)] uppercase tracking-[0.2em] animate-pulse">
              {category === 'video' ? 'Buffering Stream...' : 'Loading Preview...'}
            </p>
            {selectedFile && selectedFile.size > 0 && (
              <p className="text-[9px] text-[var(--esc-muted)] font-mono">
                {humanSize(selectedFile.size)}
              </p>
            )}
          </div>
        </div>
      );
    }

    if (error) {
      return (
        <div className="flex flex-col items-center gap-4 p-8 text-center animate-in fade-in zoom-in">
          <AlertCircle className="w-12 h-12 text-[var(--esc-warning)] opacity-50" />
          <p className="text-xs text-[var(--esc-warning)] font-medium leading-relaxed max-w-[220px]">{error}</p>
          <Button
            variant="outline"
            size="sm"
            className="mt-2 border-2 border-[var(--esc-border)] text-[var(--esc-warning)] hover:bg-[var(--esc-warning)]/10 h-8 text-[10px] font-bold uppercase tracking-widest gap-2"
            onClick={triggerRetry}
          >
            <RotateCw className="w-3 h-3" /> Retry
          </Button>
        </div>
      );
    }

    // ─── IMAGE ─────────────────────────────────────────────────────────
    if (category === 'image' && previewUrl) {
      return (
        <div className="esc-checkerboard w-full h-full relative flex items-center justify-center animate-in fade-in duration-700">
          <img
            src={previewUrl}
            className="max-w-full max-h-[80vh] object-contain rounded-[32px] p-4 border-2 border-[var(--esc-border)] bg-[var(--esc-canvas)]"
            alt={selectedFile?.name || "Preview"}
            decoding="async"
            onError={() => setError("Failed to render image. The file may be corrupt.")}
          />
        </div>
      );
    }

    // ─── VIDEO ─────────────────────────────────────────────────────────
    if (category === 'video' && previewUrl) {
      const isSmallVideo = (selectedFile?.size || 0) < SMALL_VIDEO_THRESHOLD;
      return (
        <div className="w-full h-full relative flex items-center justify-center animate-in fade-in duration-700 bg-[var(--esc-surface-alt)]">
          <video
            controls
            autoPlay={false}
            playsInline
            preload={isSmallVideo ? "auto" : "metadata"}
            src={previewUrl}
            className="max-w-full max-h-[80vh] rounded-[32px] border-2 border-[var(--esc-border)] bg-[var(--esc-canvas)]"
            onError={() => setError("Failed to play video. Format may not be supported by your browser.")}
          >
            Your browser does not support this video format.
          </video>
          {directStreamUrl && (
            <div className="absolute bottom-3 right-3">
              <Badge className="bg-[var(--esc-primary)]/20 text-[var(--esc-text)] border-2 border-[var(--esc-border)] text-[9px] font-bold uppercase tracking-widest">
                ⚡ Direct Stream
              </Badge>
            </div>
          )}
        </div>
      );
    }

    // ─── AUDIO ─────────────────────────────────────────────────────────
    if (category === 'audio' && previewUrl) {
      return (
        <div className="w-full h-full flex flex-col items-center justify-center gap-6 animate-in fade-in duration-700 p-8">
          <div className="w-20 h-20 bg-[var(--esc-primary)]/20 rounded-2xl border-2 border-[var(--esc-border)] flex items-center justify-center">
            <span className="text-3xl">🎵</span>
          </div>
          <p className="text-xs text-[var(--esc-muted)] font-medium">{selectedFile?.name}</p>
          <audio
            controls
            src={previewUrl}
            className="w-full max-w-[300px]"
            preload="metadata"
            onError={() => setError("Failed to play audio. Format may not be supported by your browser.")}
          />
        </div>
      );
    }

    // ─── PDF ───────────────────────────────────────────────────────────
    if (category === 'pdf' && previewUrl) {
      return (
        <div className="w-full h-full animate-in fade-in duration-700">
          <iframe
            src={previewUrl}
            className="w-full h-full bg-[var(--esc-canvas)] rounded-2xl"
            title="PDF Preview"
          />
        </div>
      );
    }

    // ─── TEXT / CODE ───────────────────────────────────────────────────
    if ((category === 'text' || category === 'code') && previewUrl) {
      return (
        <div className="esc-code-view w-full h-full p-6 overflow-auto font-mono text-[10px] leading-relaxed scrollbar-hide animate-in fade-in duration-700">
          <PreviewText contentUrl={previewUrl} />
        </div>
      );
    }

    // ─── UNSUPPORTED FALLBACK ──────────────────────────────────────────
    if (!isSupported || category === 'unsupported') {
      return (
        <div className="flex flex-col items-center gap-6 p-8 text-center">
          <div className="relative">
            <div className="absolute inset-0 bg-[var(--esc-primary)]/20 blur-2xl rounded-full" />
            <FileQuestion className="w-16 h-16 text-[var(--esc-muted)] relative z-10" />
          </div>
          <div className="space-y-2 relative z-10">
            <h4 className="text-xs font-bold text-[var(--esc-text)] uppercase tracking-[0.15em]">Preview Not Available</h4>
            <p className="text-[10px] text-[var(--esc-muted)] leading-relaxed max-w-[200px]">
              Native preview is not supported for <span className="text-[var(--esc-text)] font-mono">.{ext}</span> files.
            </p>
          </div>
          <Button
            onClick={handleDownload}
            className="bg-[var(--esc-surface-alt)] border-2 border-[var(--esc-border)] text-[var(--esc-canvas)] hover:bg-[var(--esc-ink)] h-9 px-6 rounded-xl gap-2 font-bold text-[10px] uppercase tracking-widest transition-all"
          >
            <Download className="w-3.5 h-3.5" /> Download to View
          </Button>
        </div>
      );
    }

    // Fallback icon — no objectUrl yet (still at initial state before load starts)
    if (selectedFile) {
      return getFileIcon(selectedFile.name, selectedFile.isDirectory, "w-20 h-20 transition-transform group-hover:scale-110 duration-500 z-10 relative");
    }

    return null;
  };

  return (
    <AnimatePresence mode="wait">
      {selectedFile ? (
        <motion.div
          key={selectedFile.id}
          initial={{ opacity: 0, x: 20 }}
          animate={{ opacity: 1, x: 0 }}
          exit={{ opacity: 0, x: 20 }}
          className="esc-preview-backdrop"
        >
          <div className="esc-card esc-preview-shell p-0 flex flex-col overflow-hidden">
            <div className="flex items-center justify-between border-b-2 border-[var(--esc-border)] px-6 py-4 shrink-0">
            <Button variant="ghost" size="icon" className="h-8 w-8 text-[var(--esc-text)] md:hidden" onClick={onClose}>
              <ArrowLeft className="w-5 h-5" />
            </Button>
            <h3 className="font-bold text-sm tracking-widest uppercase text-[var(--esc-muted)] hidden md:block">Details</h3>
            <div className="flex-1 md:hidden" />
            <Button variant="ghost" size="icon" className="h-8 w-8 text-[var(--esc-text)]" onClick={onClose}>
              <ChevronUp className="w-4 h-4 hidden md:block" />
            </Button>
            </div>

            <div className="flex-1 overflow-y-auto space-y-8 px-6 py-6">
            <div className="shrink-0 w-full min-h-[180px] bg-[var(--esc-surface-alt)] rounded-[2rem] border-2 border-[var(--esc-border)] flex items-center justify-center mb-8 relative overflow-hidden group">
              <div className="absolute inset-0 bg-[var(--esc-primary)]/5 opacity-0 group-hover:opacity-100 transition-opacity" />
              {renderPreviewContent()}
            </div>
            <div>
              <h3 className="text-xl font-bold break-words pr-4 text-[var(--esc-text)] leading-tight">{selectedFile.name}</h3>
              <div className="flex items-center gap-2 mt-2">
                <Badge className="bg-[var(--esc-primary)]/20 text-[var(--esc-text)] border-2 border-[var(--esc-border)] text-[10px] uppercase font-bold tracking-widest">
                  {selectedFile.isDirectory ? "Folder" : ext.toUpperCase() || 'Unknown'}
                </Badge>
                {category !== 'unsupported' && category !== 'text' && (
                  <Badge className="bg-[var(--esc-success)] text-[var(--esc-canvas)] border-2 border-[var(--esc-border)] text-[10px] uppercase font-bold tracking-widest">
                    {category}
                  </Badge>
                )}
                <span className="text-[10px] text-[var(--esc-muted)] font-mono uppercase tracking-widest">{formatSize(selectedFile.size)}</span>
              </div>
            </div>

            <div className="space-y-5 pt-6 border-t-2 border-[var(--esc-border)]">
              <div className="grid grid-cols-2 gap-4">
                <div className="space-y-1">
                  <label className="text-[9px] font-bold text-[var(--esc-muted)] uppercase tracking-widest block">Modified</label>
                  <p className="text-xs font-mono text-[var(--esc-text)]">{formatDate(selectedFile.lastModified)}</p>
                </div>
                {category !== 'unsupported' && (
                  <div className="space-y-1">
                    <label className="text-[9px] font-bold text-[var(--esc-muted)] uppercase tracking-widest block">MIME Type</label>
                    <p className="text-xs font-mono text-[var(--esc-text)]">{MIME_MAP[ext] || 'unknown'}</p>
                  </div>
                )}
              </div>
              <div className="space-y-2">
                <label className="text-[9px] font-bold text-[var(--esc-muted)] uppercase tracking-widest block">Unified Path</label>
                <div className="flex items-center gap-2 px-3 py-2 bg-[var(--esc-divider)] border-2 border-[var(--esc-border)] rounded-xl flex-wrap">
                  <HardDrive className="w-3.5 h-3.5 text-[var(--esc-text)] shrink-0" />
                  <p className="text-[10px] font-mono text-[var(--esc-text)] break-all">/Storage/{selectedFile.path || "root"}</p>
                </div>
              </div>
            </div>

            <div className="pt-8 space-y-3 pb-4">
              <Button
                className="w-full bg-[var(--esc-primary)] hover:bg-[var(--esc-primary)]/80 h-11 rounded-xl gap-2 font-bold text-[var(--esc-text)] active:scale-95 transition-all"
                onClick={handleDownload}
              >
                <Download className="w-4 h-4" /> Download
              </Button>
              <div className="grid grid-cols-2 gap-3">
                {canRename && (
                  <Button variant="outline" className="border-2 border-[var(--esc-border)] bg-[var(--esc-surface)] h-10 rounded-xl gap-2 hover:bg-[var(--esc-divider)] font-bold text-[var(--esc-text)] text-xs" onClick={() => onRename(selectedFile)}>
                    <FileEdit className="w-3.5 h-3.5" /> Rename
                  </Button>
                )}
                <Button variant="outline" className="border-2 border-[var(--esc-border)] bg-[var(--esc-surface)] h-10 rounded-xl gap-2 hover:bg-[var(--esc-divider)] font-bold text-[var(--esc-text)] text-xs" onClick={() => onShare(selectedFile)}>
                  <Share2 className="w-3.5 h-3.5" /> Share
                </Button>
                {canRename && (
                  <Button variant="outline" className="border-2 border-[var(--esc-border)] bg-[var(--esc-surface)] h-10 rounded-xl gap-2 hover:bg-[var(--esc-divider)] font-bold text-[var(--esc-text)] text-xs" onClick={() => onMove(selectedFile)}>
                    <Move className="w-3.5 h-3.5" /> Move
                  </Button>
                )}
                {canDelete && (
                  <Button variant="outline" className="border-2 border-[var(--esc-border)] bg-[var(--esc-surface)] h-10 rounded-xl gap-2 hover:bg-[var(--esc-divider)] font-bold text-[var(--esc-warning)] text-xs" onClick={() => onDelete(selectedFile)}>
                    <Trash2 className="w-3.5 h-3.5" /> Delete
                  </Button>
                )}
              </div>
            </div>
            </div>
          </div>
        </motion.div>
      ) : (
        <div className="h-full flex flex-col items-center justify-center text-[var(--esc-muted)] p-12 text-center md:flex hidden">
          <div className="w-20 h-20 bg-[var(--esc-surface-alt)] rounded-[2.5rem] border-2 border-[var(--esc-border)] flex items-center justify-center mb-6">
            <Eye className="w-8 h-8 text-[var(--esc-canvas)] opacity-20" />
          </div>
          <h3 className="text-sm font-bold uppercase tracking-widest text-[var(--esc-text)]">Vault Details</h3>
          <p className="text-xs mt-3 leading-relaxed">Select a file to inspect metadata and generated previews</p>
        </div>
      )}
    </AnimatePresence>
  );
}
