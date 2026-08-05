import { useNavigate } from "react-router";
import { motion, AnimatePresence } from "motion/react";
import React, { useState, useEffect, useContext, useRef, useCallback } from "react";
import {
  ChevronLeft,
  ChevronRight,
  HardDrive,
  Upload,
  FolderPlus,
  Search,
  Folder,
  FileText,
  Image as ImageIcon,
  Film,
  Music,
  MoreVertical,
  Activity,
  FolderOpen,
  Clock,
  RefreshCw,
  AlertCircle,
  Plus
} from "lucide-react";
import { Link } from "react-router";
import { useFilesQuery, useFileMutations } from "../../hooks/api/useFiles";
import { Button } from "../ui/button";
import { Input } from "../ui/input";
import { Card } from "../ui/card";
import { AppStateContext } from "../../contexts";
import { toast } from "sonner";
import { FileDetails } from "./FileDetails";
import { androidBridge } from "../../bridge";
import { getVaultKey, encryptChunk } from '../../lib/crypto';
import { FileNode } from "../web/console/types";
import { FileListMobile } from "../shared/FileListMobile";
import { consoleFetch } from "../../lib/apiUtils";
import ResumableUploadManager from "../../lib/upload/ResumableUploadManager";

export function formatSize(bytes: number) {
  if (bytes === 0) return "0 B";
  const k = 1024;
  const sizes = ["B", "KB", "MB", "GB", "TB"];
  const i = Math.floor(Math.log(bytes) / Math.log(k));
  return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + " " + sizes[i];
}

export function formatDate(timestamp: number) {
  if (!timestamp) return "Unknown";
  const date = new Date(timestamp);
  const now = new Date();
  const diffMs = now.getTime() - date.getTime();
  const diffMins = Math.floor(diffMs / 60000);
  const diffHours = Math.floor(diffMins / 60);
  const diffDays = Math.floor(diffHours / 24);

  if (diffMins < 1) return "Just now";
  if (diffMins < 60) return `${diffMins} mins ago`;
  if (diffHours < 24) return `${diffHours} hours ago`;
  if (diffDays === 1) return "Yesterday";
  if (diffDays < 7) return `${diffDays} days ago`;

  return date.toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: date.getFullYear() !== now.getFullYear() ? 'numeric' : undefined });
}

function buildEncodedUploadChunkQuery(params: {
  filename: string;
  chunkIndex: number;
  totalChunks: number;
  totalSize: number;
  path?: string;
}) {
  const pairs: Array<[string, string]> = [
    ['filename', params.filename],
    ['chunkIndex', String(params.chunkIndex)],
    ['totalChunks', String(params.totalChunks)],
    ['totalSize', String(params.totalSize)],
  ];

  if (params.path) {
    pairs.push(['path', params.path]);
  }

  return pairs
    .map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`)
    .join('&');
}

export function AndroidBrowser({ initialPath = "" }: { initialPath?: string } = {}) {
  const navigate = useNavigate();
  const ctx = useContext(AppStateContext);
  const appState = ctx?.state;
  const [searchQuery, setSearchQuery] = useState("");
  const [showSearch, setShowSearch] = useState(false);
  const [selectedFile, setSelectedFile] = useState<any | null>(null);

  const [currentPath, setCurrentPath] = useState(initialPath);
  const [isFabOpen, setIsFabOpen] = useState(false);
  const [uploadProgress, setUploadProgress] = useState<any | null>(null);

  const [showCreateFolder, setShowCreateFolder] = useState(false);
  const [newFolderName, setNewFolderName] = useState("");
  const [folderError, setFolderError] = useState("");

  const fileInputRef = useRef<HTMLInputElement>(null);
  const resumableControllerRef = useRef<any | null>(null);

  const isOnline = appState?.node?.isRunning ?? false;

  const { data: filesData, isLoading: loading, refetch } = useFilesQuery(currentPath, "", undefined);
  const { createFolderMutation } = useFileMutations();

  useEffect(() => {
    if (isOnline) {
      refetch();
    }
  }, [isOnline, currentPath, refetch]);

  const files: FileNode[] = filesData || [];

  const getFileIcon = (file: any) => {
    if (file.isDirectory) return <Folder className="w-6 h-6 text-primary" />;
    const ext = file.name.split('.').pop()?.toLowerCase();

    if (['png', 'jpg', 'jpeg', 'webp', 'gif'].includes(ext))
      return <ImageIcon className="w-6 h-6 text-[#A855F7]" />;
    if (['mp4', 'mov', 'avi', 'mkv'].includes(ext))
      return <Film className="w-6 h-6 text-orange-400" />;
    if (['mp3', 'wav'].includes(ext))
      return <Music className="w-6 h-6 text-pink-400" />;

    return <FileText className="w-6 h-6 text-muted-foreground" />;
  };

  const filteredFiles = files.filter(f =>
    f.name.toLowerCase().includes(searchQuery.toLowerCase())
  );

  const handleNavigateFolder = (folderName: string) => {
    setCurrentPath(prev => prev ? `${prev}/${folderName}` : folderName);
  };

  const handleUploadFileClick = () => {
    setIsFabOpen(false);
    fileInputRef.current?.click();
  };

  const handleFileChange = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    const token = sessionStorage.getItem("cloud_storage_android_token") || '';
    const CHUNK_SIZE = 5 * 1024 * 1024;
    const totalChunks = Math.max(1, Math.ceil(file.size / CHUNK_SIZE));

    setUploadProgress({ fileName: `Uploading ${file.name}...`, progress: 0 });

    try {
      for (let chunkIndex = 0; chunkIndex < totalChunks; chunkIndex++) {
        const start = chunkIndex * CHUNK_SIZE;
        const end = Math.min(start + CHUNK_SIZE, file.size);
        const chunkSlice = file.slice(start, end);
        let chunkData: Blob | Uint8Array = chunkSlice;

        if (currentPath && currentPath.includes('SecureVault')) {
          const key = await getVaultKey();
          if (key) {
            const buffer = await chunkSlice.arrayBuffer();
            chunkData = await encryptChunk(key, new Uint8Array(buffer));
          }
        }

        await new Promise<void>((resolve, reject) => {
          const xhr = new XMLHttpRequest();
          const uploadQuery = buildEncodedUploadChunkQuery({
            filename: file.name,
            chunkIndex,
            totalChunks,
            totalSize: file.size,
            path: currentPath || undefined,
          });
          const uploadUrl = `http://127.0.0.1:8080/api/upload_chunk?${uploadQuery}`;
          xhr.open("POST", uploadUrl);
          xhr.setRequestHeader('Authorization', `Bearer ${token}`);
          xhr.setRequestHeader('Content-Type', 'application/octet-stream');

          xhr.upload.addEventListener('progress', (event) => {
            if (event.lengthComputable) {
              const totalUploaded = (chunkIndex * CHUNK_SIZE) + event.loaded;
              setUploadProgress(prev => prev ? { ...prev, progress: Math.round((totalUploaded / file.size) * 100) } : null);
            }
          });

          xhr.onload = () => {
            let payload: any = {};
            try {
              payload = JSON.parse(xhr.responseText || "{}");
            } catch {
              payload = {};
            }

            if (xhr.status === 200 && payload.success !== false) {
              resolve();
            } else {
              reject(new Error(payload.error || `Server error ${xhr.status}`));
            }
          };
          xhr.onerror = () => reject(new Error('Network error'));
          xhr.send(chunkData);
        });
      }

      const completeParams = new URLSearchParams({ filename: file.name });
      if (currentPath) completeParams.set("path", currentPath);
      const completeRes = await consoleFetch(`http://127.0.0.1:8080/api/upload_complete?${completeParams.toString()}`, {
        method: "POST",
        headers: {
          Authorization: `Bearer ${token}`
        }
      });

      if (!completeRes.ok) {
        throw new Error(`Finalize failed (${completeRes.status})`);
      }

      setUploadProgress(null);
      // toast.success(`Uploaded: ${file.name}`);
      const appSet = JSON.parse(localStorage.getItem('appSettings') || '{}');
      if (appSet.notifications !== 'None') {
        androidBridge.showNotification("Upload Complete", file.name);
      }
      refetch();
    } catch (err: any) {
      setUploadProgress(null);
      toast.error(`Upload failed: ${err.message}`);
    }

    // Reset input
    if (fileInputRef.current) fileInputRef.current.value = "";
  };

  const handleCreateFolderClick = () => {
    setIsFabOpen(false);
    setNewFolderName("");
    setFolderError("");
    setShowCreateFolder(true);
  };

  const submitCreateFolder = async () => {
    const name = newFolderName.trim();
    if (!name) {
      setFolderError("Folder name cannot be empty");
      return;
    }
    if (name.includes("/") || name.includes("\\")) {
      setFolderError("Folder name contains invalid characters");
      return;
    }

    setShowCreateFolder(false);

    try {
      const actualPath = currentPath === "/" ? "" : currentPath;

      await createFolderMutation.mutateAsync({ name, path: actualPath });
      toast.success("Folder created");

      const appSet = JSON.parse(localStorage.getItem('appSettings') || '{}');
      if (appSet.notifications !== 'None') {
        androidBridge.showNotification("Folder Created", name);
      }

      refetch();
    } catch (err: any) {
      toast.error(err.message || "Failed to create folder");
    }
  };

  const handleImportDevice = () => {
    setIsFabOpen(false);
    androidBridge.selectFolder();
  };

  // New resumable upload handler (large files >10MB)
  const handleFileChange2 = async (e: React.ChangeEvent<HTMLInputElement>) => {
    const file = e.target.files?.[0];
    if (!file) return;

    const LARGE_THRESHOLD = 10 * 1024 * 1024; // 10MB

    if (file.size > LARGE_THRESHOLD) {
      const manager = new ResumableUploadManager();
      setUploadProgress({ fileName: `Uploading ${file.name}...`, progress: 0, state: 'uploading' });

      const controller = await manager.upload(file, currentPath || '', {
        onProgress: (percent: number) => {
          setUploadProgress((prev: any) => ({ ...(prev || {}), fileName: `Uploading ${file.name}...`, progress: percent, state: 'uploading' }));
        },
        onState: (state) => {
          setUploadProgress((prev: any) => ({ ...(prev || {}), state }));
          if (state === 'completed') {
            setUploadProgress(null);
            refetch();
            const appSet = JSON.parse(localStorage.getItem('appSettings') || '{}');
            if (appSet.notifications !== 'None') androidBridge.showNotification('Upload Complete', file.name);
          }
        },
        onPaused: () => {
          setUploadProgress((prev: any) => ({ ...(prev || {}), state: 'paused' }));
        }
      }, async (chunk: Blob) => {
        if (currentPath && currentPath.includes('SecureVault')) {
          const key = await getVaultKey();
          if (key) {
            const buffer = await chunk.arrayBuffer();
            return await encryptChunk(key, new Uint8Array(buffer));
          }
        }
        return chunk;
      });

      resumableControllerRef.current = controller;

      if (fileInputRef.current) fileInputRef.current.value = "";
      return;
    }

    // Fallback to existing small-file uploader
    // Reuse existing handler to avoid duplication
    return handleFileChange(e as any);
  };

  const pathParts = currentPath ? currentPath.split('/') : [];

  return (
    <div className="min-h-screen glass-panel backdrop-blur-md text-foreground pb-32">
      {/* Header */}
      <div className="px-6 pt-10 pb-4">
        <div className="flex items-center justify-between mb-6">
          <Button
            variant="ghost"
            size="icon"
            onClick={() => navigate(-1)}
            className="rounded-full hover:bg-secondary"
          >
            <ChevronLeft className="w-6 h-6" />
          </Button>
          <div className="text-center">
            <h1 className="text-lg font-bold tracking-tight">Cloud Drive</h1>
            {!isOnline && (
              <div className="flex items-center gap-1 justify-center mt-0.5">
                <div className="w-1.5 h-1.5 rounded-full bg-destructive animate-pulse" />
                <span className="text-[10px] text-destructive font-bold uppercase tracking-widest">Offline</span>
              </div>
            )}
            {isOnline && (
              <div className="flex items-center gap-1 justify-center mt-0.5">
                <div className="w-1.5 h-1.5 rounded-full bg-success" />
                <span className="text-[10px] text-success font-bold uppercase tracking-widest">Connected</span>
              </div>
            )}
          </div>
          <div className="flex gap-1">
            <Button
              variant="ghost"
              size="icon"
              onClick={() => refetch()}
              disabled={!isOnline || loading}
              className="rounded-full hover:bg-secondary"
            >
              <RefreshCw className={`w-5 h-5 ${loading ? 'animate-spin' : ''}`} />
            </Button>
            <Button
              variant="ghost"
              size="icon"
              onClick={() => setShowSearch(!showSearch)}
              className={`rounded-full hover:bg-secondary ${showSearch ? 'text-primary' : ''}`}
            >
              <Search className="w-5 h-5" />
            </Button>
          </div>
        </div>

        <AnimatePresence>
          {showSearch && (
            <motion.div
              initial={{ height: 0, opacity: 0 }}
              animate={{ height: "auto", opacity: 1 }}
              exit={{ height: 0, opacity: 0 }}
              className="mb-4 overflow-hidden"
            >
              <Input
                placeholder="Search files..."
                value={searchQuery}
                onChange={(e) => setSearchQuery(e.target.value)}
                className="h-12 glass-panel backdrop-blur-md border-white/10 dark:border-white/5 rounded-2xl px-5 focus:ring-[#6fc2ff]"
              />
            </motion.div>
          )}
        </AnimatePresence>

        {/* Path Bar Component */}
        <div className="flex items-center gap-2 px-4 py-3 glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 rounded-2xl mb-2 overflow-x-auto scrollbar-hide">
          <HardDrive
            className="w-4 h-4 text-primary shrink-0 cursor-pointer"
            onClick={() => setCurrentPath("/")}
          />
          <div className="flex items-center gap-1 text-[11px] font-bold text-muted-foreground whitespace-nowrap">
            <span
              className={`cursor-pointer hover:text-foreground transition-colors ${!currentPath ? 'text-foreground' : ''}`}
              onClick={() => setCurrentPath("/")}
            >
              {appState?.node?.folderName || "Drive"}
            </span>
            {pathParts.map((part, idx) => (
              <React.Fragment key={idx}>
                <ChevronRight className="w-3 h-3 text-[#4B5563] shrink-0" />
                <span
                  className={`cursor-pointer hover:text-foreground transition-colors ${idx === pathParts.length - 1 ? 'text-primary' : ''}`}
                  onClick={() => {
                    const newPath = pathParts.slice(0, idx + 1).join('/');
                    setCurrentPath(newPath);
                  }}
                >
                  {part}
                </span>
              </React.Fragment>
            ))}
          </div>
        </div>
      </div>

      {/* File List */}
      <div className="px-6 space-y-3">
        {!isOnline && (
          <div className="py-20 flex flex-col items-center justify-center text-center px-10">
            <div className="w-20 h-20 glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 rounded-full flex items-center justify-center mb-6 shadow-inner">
              <AlertCircle className="w-10 h-10 text-muted-foreground" />
            </div>
            <h3 className="text-xl font-bold">Platform Disconnected</h3>
            <p className="text-xs text-muted-foreground mt-3 leading-relaxed">
              The storage platform is currently offline. <br /> Start it from the dashboard to access files.
            </p>
            <Link to="/">
              <Button className="mt-8 rounded-xl h-12 bg-secondary hover:bg-secondary/80 px-8">Return to Dashboard</Button>
            </Link>
          </div>
        )}

        {isOnline && loading && files.length === 0 && (
          <div className="space-y-3 mt-4">
            {[1, 2, 3, 4, 5].map(i => (
              <div key={i} className="glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 p-4 flex items-center gap-4 rounded-2xl animate-pulse">
                <div className="w-14 h-14 rounded-2xl bg-secondary" />
                <div className="flex-1 space-y-2">
                  <div className="h-4 bg-secondary rounded w-2/3" />
                  <div className="h-3 bg-secondary rounded w-1/3" />
                </div>
              </div>
            ))}
          </div>
        )}

        {isOnline && filteredFiles.length === 0 && !loading && (
          <div className="py-20 flex flex-col items-center justify-center text-center">
            <div className="w-24 h-24 glass-panel backdrop-blur-md rounded-[2rem] flex items-center justify-center border border-white/10 dark:border-white/5 mb-6 shadow-inner">
              <FolderOpen className="w-10 h-10 text-muted-foreground" />
            </div>
            <h3 className="text-lg font-bold">This folder is empty</h3>
            <p className="text-sm text-muted-foreground mt-2 leading-relaxed">Tap the + button to upload items or<br />create a new folder to organize.</p>
          </div>
        )}

        {isOnline && !loading && (
          <FileListMobile
            files={filteredFiles}
            getFileIcon={getFileIcon}
            formatSize={formatSize}
            formatDate={formatDate}
            onNavigateFolder={handleNavigateFolder}
            onSelectFile={setSelectedFile}
            onMoreClick={(e, file) => {
              e.stopPropagation();
              setSelectedFile(file);
            }}
          />
        )}
      </div>

      {/* FAB */}
      {isOnline && (
        <div className="fixed bottom-28 right-6 z-40 flex flex-col items-end">
          <AnimatePresence>
            {isFabOpen && (
              <motion.div
                initial={{ opacity: 0, y: 20, scale: 0.8 }}
                animate={{ opacity: 1, y: 0, scale: 1 }}
                exit={{ opacity: 0, y: 20, scale: 0.8 }}
                className="flex flex-col gap-3 mb-4 items-end"
              >
                <Button onClick={handleUploadFileClick} className="h-12 px-5 rounded-full glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 shadow-xl text-sm font-medium hover:bg-secondary flex gap-3">
                  Upload File <Upload className="w-4 h-4 text-primary" />
                </Button>
                <Button onClick={handleCreateFolderClick} className="h-12 px-5 rounded-full glass-panel backdrop-blur-md border border-white/10 dark:border-white/5 shadow-xl text-sm font-medium hover:bg-secondary flex gap-3">
                  Create Folder <FolderPlus className="w-4 h-4 text-success" />
                </Button>
              </motion.div>
            )}
          </AnimatePresence>

          <Button
            onClick={() => setIsFabOpen(!isFabOpen)}
            className={`w-16 h-16 rounded-[2rem] shadow-2xl shadow-primary/30 text-foreground flex items-center justify-center active:scale-95 transition-all duration-200 ${isFabOpen ? 'bg-secondary rotate-45' : 'bg-primary shadow-[0_4px_20px_rgba(var(--primary),0.4)]'}`}
          >
            <Plus className="w-8 h-8" />
          </Button>
        </div>
      )}

      {/* Upload Progress Toast */}
      <AnimatePresence>
        {uploadProgress && (
          <motion.div
            initial={{ opacity: 0, y: 50 }}
            animate={{ opacity: 1, y: 0 }}
            exit={{ opacity: 0, y: 50, scale: 0.9 }}
            className="fixed bottom-32 left-6 right-6 z-50 p-4 glass-panel backdrop-blur-md/95 backdrop-blur-xl border border-white/10 dark:border-white/5 rounded-2xl shadow-2xl"
          >
            <div className="flex justify-between items-center mb-3">
              <span className="text-sm font-bold text-foreground truncate max-w-[200px]">{uploadProgress.fileName}</span>
              <span className="text-xs text-primary font-bold">{uploadProgress.progress}%</span>
            </div>
            <div className="h-2 w-full glass-panel backdrop-blur-md rounded-full overflow-hidden">
              <motion.div
                className="h-full bg-gradient-to-r from-[#6fc2ff] to-[#A855F7]"
                initial={{ width: 0 }}
                animate={{ width: `${uploadProgress.progress}%` }}
              />
            </div>
            <div className="mt-3 flex gap-2 justify-end">
              {uploadProgress.state === 'paused' && (
                <>
                  <Button size="sm" onClick={() => { resumableControllerRef.current?.resume?.(); setUploadProgress((p: any) => ({ ...(p || {}), state: 'uploading' })); }}>Resume</Button>
                  <Button variant="ghost" size="sm" onClick={async () => { await resumableControllerRef.current?.cancel?.(); setUploadProgress(null); }}>Cancel</Button>
                </>
              )}
              {uploadProgress.state === 'failed' && (
                <Button size="sm" onClick={() => { resumableControllerRef.current?.resume?.(); setUploadProgress((p: any) => ({ ...(p || {}), state: 'uploading' })); }}>Retry</Button>
              )}
            </div>
          </motion.div>
        )}
      </AnimatePresence>

      {/* Bottom Removed for Full Scroll */}

      {/* File Details Overlay */}
      <AnimatePresence>
        {selectedFile && (
          <FileDetails
            file={selectedFile}
            onClose={() => setSelectedFile(null)}
            onDownload={() => {
              toast.success("Download started!");
              setSelectedFile(null);
            }}
            onShare={() => {
              androidBridge.shareInvite();
              setSelectedFile(null);
            }}
            onDelete={() => {
              toast.error("Delete pending implementation");
              setSelectedFile(null);
            }}
          />
        )}
      </AnimatePresence>
      <input type="file" ref={fileInputRef} onChange={handleFileChange2} className="hidden" />

      {/* Create Folder Modal */}
      {showCreateFolder && (
        <div className="fixed inset-0 z-50 flex items-center justify-center p-4 bg-black/60 backdrop-blur-sm">
          <Card className="w-full max-w-sm glass-panel backdrop-blur-md border-white/10 dark:border-white/5 p-6 shadow-2xl">
            <h3 className="text-xl font-bold text-foreground mb-4">Create Folder</h3>
            <Input
              value={newFolderName}
              onChange={(e) => {
                setNewFolderName(e.target.value);
                setFolderError("");
              }}
              placeholder="Folder name"
              className="glass-panel backdrop-blur-md border-white/10 dark:border-white/5 text-foreground"
              autoFocus
            />
            {folderError && <p className="text-red-400 text-xs mt-2">{folderError}</p>}
            <div className="flex justify-end gap-3 mt-6">
              <Button variant="ghost" className="text-gray-400 hover:text-foreground" onClick={() => setShowCreateFolder(false)}>Cancel</Button>
              <Button className="bg-blue-600 hover:bg-blue-700 text-foreground" onClick={submitCreateFolder}>Create</Button>
            </div>
          </Card>
        </div>
      )}
    </div>
  );
}
