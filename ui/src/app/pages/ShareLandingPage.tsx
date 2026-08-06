import React, { useEffect, useState } from 'react';
import { useParams } from 'react-router';
import { Cloud, Download, File, Folder, HardDrive, FileText, AlertCircle, RefreshCw } from 'lucide-react';
import { Card } from '../components/ui/card';
import { Button } from '../components/ui/button';
import { consoleFetch } from '../lib/apiUtils';
import { motion } from 'motion/react';

export const ShareLandingPage: React.FC = () => {
  const { token } = useParams<{ token?: string }>();
  
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState('');
  const [shareData, setShareData] = useState<any>(null);
  
  // Try to extract node ID from the token if it's in the format NODEID_SOMETHING
  // If not, we might need to rely on the backend being able to route it (which requires node ID in relay)
  const nodeId = token?.includes('_') ? token.split('_')[0] : token;

  const fetchShareData = async () => {
    if (!token) {
      setError('Invalid share link.');
      setLoading(false);
      return;
    }

    setLoading(true);
    setError('');

    try {
      // For local development
      const isRemote = !window.Android;
      const baseUrl = isRemote ? '' : 'http://127.0.0.1:8080';
      
      const headers: Record<string, string> = {};
      if (isRemote && nodeId) {
        headers['X-Node-Id'] = nodeId;
      }
      
      // Notice: No X-Session-Token or Authorization headers are sent for this public endpoint
      const res = await consoleFetch(`${baseUrl}/api/share/${encodeURIComponent(token)}/files?t=${Date.now()}`, {
        method: 'GET',
        headers,
        cache: 'no-store'
      });

      if (!res.ok) {
        if (res.status === 404) {
          setError('This share link has expired or does not exist.');
        } else if (res.status === 401 || res.status === 403) {
          setError('You do not have permission to access this link.');
        } else if (res.status === 503 || res.status === 504) {
          setError('The host node is currently offline.');
        } else {
          setError(`Failed to load shared files (HTTP ${res.status}).`);
        }
        setLoading(false);
        return;
      }

      const data = await res.json();
      setShareData(data);
    } catch (err: any) {
      console.error('[SHARE] Failed to fetch share data:', err);
      setError('Could not connect to the host node. Please try again later.');
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    fetchShareData();
  }, [token]);

  const handleDownload = (itemPath: string, isFolder: boolean) => {
    if (!token) return;
    
    const isRemote = !window.Android;
    const baseUrl = isRemote ? '' : 'http://127.0.0.1:8080';
    
    // Create download URL
    const encodedPath = encodeURIComponent(itemPath);
    let url = `${baseUrl}/api/share/${encodeURIComponent(token)}/download?path=${encodedPath}`;
    
    if (isRemote && nodeId) {
      url += `&nodeId=${encodeURIComponent(nodeId)}`;
    }
    
    // Trigger download
    window.location.href = url;
  };

  if (loading) {
    return (
      <div className="h-dvh w-full bg-background flex flex-col items-center justify-center">
        <div className="w-16 h-16 bg-primary/20 rounded-2xl flex items-center justify-center mb-6 animate-pulse">
          <Cloud className="w-8 h-8 text-primary animate-bounce" />
        </div>
        <h2 className="text-xl font-bold text-foreground">Accessing Shared Files...</h2>
        <p className="text-muted-foreground mt-2">Connecting to host node securely</p>
      </div>
    );
  }

  if (error) {
    return (
      <div className="h-dvh w-full bg-background flex flex-col items-center justify-center p-6">
        <Card className="max-w-md w-full bg-card/80 backdrop-blur-xl border-border p-8 text-center rounded-3xl shadow-2xl">
          <div className="w-16 h-16 bg-destructive/10 rounded-full flex items-center justify-center mx-auto mb-6">
            <AlertCircle className="w-8 h-8 text-destructive" />
          </div>
          <h2 className="text-2xl font-bold text-foreground mb-4">Link Unavailable</h2>
          <p className="text-muted-foreground mb-8">{error}</p>
          <Button 
            onClick={fetchShareData}
            variant="outline" 
            className="w-full gap-2 rounded-xl"
          >
            <RefreshCw className="w-4 h-4" /> Try Again
          </Button>
        </Card>
      </div>
    );
  }

  // Calculate stats
  const items = shareData?.items || [];
  const totalSize = items.reduce((acc: number, item: any) => acc + (item.size || 0), 0);
  
  const formatSize = (bytes: number) => {
    if (bytes === 0) return '0 B';
    const k = 1024;
    const sizes = ['B', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.floor(Math.log(bytes) / Math.log(k));
    return parseFloat((bytes / Math.pow(k, i)).toFixed(1)) + ' ' + sizes[i];
  };

  return (
    <div className="min-h-dvh w-full bg-background flex flex-col relative overflow-hidden">
      {/* Background decorations */}
      <div className="absolute top-[-20%] left-[-10%] w-[50%] h-[50%] bg-primary/10 blur-[120px] rounded-full pointer-events-none" />
      <div className="absolute bottom-[-20%] right-[-10%] w-[50%] h-[50%] bg-purple-500/10 blur-[120px] rounded-full pointer-events-none" />
      
      {/* Header */}
      <header className="h-16 bg-card/80 backdrop-blur-md border-b border-border flex items-center px-6 sticky top-0 z-20">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 bg-primary/20 rounded-xl flex items-center justify-center shadow-lg shadow-primary/20">
            <Cloud className="w-6 h-6 text-primary" />
          </div>
          <div>
            <h1 className="text-lg font-bold text-foreground leading-tight">Easy Storage Share</h1>
            <p className="text-[11px] text-muted-foreground uppercase tracking-wider font-semibold">
              Secure P2P Transfer
            </p>
          </div>
        </div>
      </header>

      {/* Main Content */}
      <main className="flex-1 max-w-5xl w-full mx-auto p-6 z-10">
        
        <div className="mb-8 bg-card/50 backdrop-blur-md border border-border p-6 rounded-2xl flex flex-col md:flex-row md:items-center justify-between gap-4">
          <div>
            <h2 className="text-2xl font-bold text-foreground mb-1">
              Shared {items.length === 1 && items[0].isDir ? 'Folder' : 'Files'}
            </h2>
            <div className="flex items-center gap-4 text-sm text-muted-foreground mt-2">
              <span className="flex items-center gap-1.5 bg-surface px-2.5 py-1 rounded-md border border-border">
                <HardDrive className="w-4 h-4 text-primary" />
                {items.length} item{items.length !== 1 && 's'}
              </span>
              <span className="flex items-center gap-1.5 bg-surface px-2.5 py-1 rounded-md border border-border">
                <FileText className="w-4 h-4 text-purple-400" />
                {formatSize(totalSize)}
              </span>
            </div>
          </div>
          
          <Button 
            onClick={() => handleDownload('/', true)}
            className="bg-primary text-primary-foreground font-bold shadow-lg shadow-primary/20 rounded-xl px-6"
          >
            <Download className="w-4 h-4 mr-2" /> Download All
          </Button>
        </div>

        <div className="bg-card/80 backdrop-blur-md border border-border rounded-2xl shadow-xl overflow-hidden">
          <div className="grid grid-cols-[1fr_100px_100px] gap-4 p-4 border-b border-border bg-surface-hover/50 text-xs font-bold text-muted-foreground uppercase tracking-wider">
            <div>Name</div>
            <div className="text-right">Size</div>
            <div className="text-right text-transparent select-none">Action</div>
          </div>
          
          <div className="divide-y divide-border">
            {items.map((item: any, idx: number) => (
              <motion.div 
                initial={{ opacity: 0, y: 10 }}
                animate={{ opacity: 1, y: 0 }}
                transition={{ delay: idx * 0.05 }}
                key={item.path}
                className="grid grid-cols-[1fr_100px_100px] gap-4 p-4 items-center hover:bg-surface-hover/80 transition-colors group"
              >
                <div className="flex items-center gap-3 overflow-hidden">
                  <div className={`p-2 rounded-lg ${item.isDir ? 'bg-blue-500/10 text-blue-500' : 'bg-surface text-muted-foreground'}`}>
                    {item.isDir ? <Folder className="w-5 h-5 fill-current/20" /> : <File className="w-5 h-5" />}
                  </div>
                  <span className="text-sm font-medium text-foreground truncate" title={item.name}>
                    {item.name}
                  </span>
                </div>
                
                <div className="text-right text-sm text-muted-foreground">
                  {item.isDir ? '—' : formatSize(item.size || 0)}
                </div>
                
                <div className="text-right">
                  <Button
                    onClick={() => handleDownload(item.path, item.isDir)}
                    variant="ghost"
                    size="sm"
                    className="opacity-0 group-hover:opacity-100 transition-opacity h-8 px-3 rounded-lg hover:bg-primary/10 hover:text-primary"
                  >
                    <Download className="w-4 h-4" />
                  </Button>
                </div>
              </motion.div>
            ))}

            {items.length === 0 && (
              <div className="p-12 text-center text-muted-foreground">
                <Folder className="w-12 h-12 mx-auto mb-4 opacity-20" />
                <p>This shared folder is empty.</p>
              </div>
            )}
          </div>
        </div>
        
      </main>
    </div>
  );
};
