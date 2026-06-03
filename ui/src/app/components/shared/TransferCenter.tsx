import { useState } from "react";
import { motion, AnimatePresence } from "motion/react";
import { 
  UploadCloud, 
  DownloadCloud, 
  CheckCircle2, 
  XCircle, 
  Clock, 
  Activity,
  File,
  X,
  Play,
  Pause
} from "lucide-react";
import { Card } from "../ui/card";
import { Button } from "../ui/button";
import { Badge } from "../ui/badge";
import { useUploadStore } from "../../stores/useUploadStore";
import { EmptyState } from "../ui/empty-state";

type Tab = 'active' | 'queued' | 'completed' | 'failed';

export function TransferCenter() {
  const [activeTab, setActiveTab] = useState<Tab>('active');
  const uploadState = useUploadStore();

  const tabs: { id: Tab; label: string; icon: React.ReactNode; count?: number }[] = [
    { id: 'active', label: 'Active', icon: <Activity className="w-4 h-4" />, count: uploadState.isUploading ? 1 : 0 },
    { id: 'queued', label: 'Queued', icon: <Clock className="w-4 h-4" />, count: 0 },
    { id: 'completed', label: 'Completed', icon: <CheckCircle2 className="w-4 h-4" />, count: uploadState.uploadStatus === 'success' ? 1 : 0 },
    { id: 'failed', label: 'Failed', icon: <XCircle className="w-4 h-4" />, count: uploadState.uploadStatus === 'error' ? 1 : 0 }
  ];

  return (
    <div className="flex flex-col h-full bg-background border border-border rounded-xl shadow-xl overflow-hidden max-w-md w-full">
      <div className="p-4 border-b border-border bg-card flex justify-between items-center">
        <h3 className="font-bold text-foreground flex items-center gap-2">
          <UploadCloud className="w-5 h-5 text-primary" />
          Transfer Center
        </h3>
        <Badge variant="outline" className="bg-primary/10 text-primary border-primary/50 text-xs">
          {uploadState.isUploading ? '1 In Progress' : 'Idle'}
        </Badge>
      </div>
      
      <div className="flex px-2 border-b border-border bg-card/50 overflow-x-auto scrollbar-none">
        {tabs.map((tab) => (
          <button
            key={tab.id}
            onClick={() => setActiveTab(tab.id)}
            className={`flex items-center gap-2 px-4 py-3 text-sm font-semibold whitespace-nowrap border-b-2 transition-colors ${
              activeTab === tab.id 
                ? 'border-primary text-primary' 
                : 'border-transparent text-muted-foreground hover:text-foreground'
            }`}
          >
            {tab.icon}
            {tab.label}
            {tab.count !== undefined && tab.count > 0 && (
              <span className={`ml-1.5 px-2 py-0.5 rounded-full text-[10px] ${
                activeTab === tab.id ? 'bg-primary/20 text-primary' : 'bg-muted text-muted-foreground'
              }`}>
                {tab.count}
              </span>
            )}
          </button>
        ))}
      </div>

      <div className="flex-1 overflow-y-auto p-4 bg-background">
        <AnimatePresence mode="popLayout">
          {activeTab === 'active' && (
            <motion.div
              initial={{ opacity: 0, x: -10 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 10 }}
              className="space-y-3"
            >
              {uploadState.isUploading ? (
                <Card className="p-4 border-border bg-card">
                  <div className="flex justify-between items-start mb-3">
                    <div className="flex items-center gap-3">
                      <div className="w-10 h-10 rounded-lg bg-primary/10 flex items-center justify-center border border-primary/20">
                        <File className="w-5 h-5 text-primary" />
                      </div>
                      <div>
                        <p className="font-semibold text-sm text-foreground truncate max-w-[200px]">
                          Uploading Files...
                        </p>
                        <p className="text-xs text-muted-foreground">
                          {uploadState.uploadStatus === 'finalizing' ? 'Finalizing...' : 
                           uploadState.uploadStatus === 'extracting' ? 'Extracting...' : 
                           'Transferring'}
                        </p>
                      </div>
                    </div>
                    <div className="flex items-center gap-1">
                      <Button variant="ghost" size="icon" className="h-8 w-8 text-muted-foreground">
                        <Pause className="w-4 h-4" />
                      </Button>
                      <Button variant="ghost" size="icon" className="h-8 w-8 text-destructive hover:bg-destructive/10">
                        <X className="w-4 h-4" />
                      </Button>
                    </div>
                  </div>
                  <div className="space-y-1.5">
                    <div className="flex justify-between text-[10px] font-semibold text-muted-foreground">
                      <span>{Math.round(uploadState.uploadProgress)}%</span>
                      <span>{uploadState.uploadProgress === 100 ? 'Almost done' : 'Calculating...'}</span>
                    </div>
                    <div className="w-full h-2 bg-muted rounded-full overflow-hidden">
                      <motion.div 
                        className="h-full bg-primary"
                        initial={{ width: 0 }}
                        animate={{ width: \`\${uploadState.uploadProgress}%\` }}
                        transition={{ ease: "linear" }}
                      />
                    </div>
                  </div>
                </Card>
              ) : (
                <EmptyState 
                  icon={<UploadCloud className="w-8 h-8 opacity-50" />}
                  title="No active transfers"
                  description="Uploads and downloads will appear here"
                  className="opacity-60"
                />
              )}
            </motion.div>
          )}

          {activeTab === 'completed' && (
            <motion.div
              initial={{ opacity: 0, x: -10 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 10 }}
              className="space-y-3"
            >
              {uploadState.uploadStatus === 'success' ? (
                <Card className="p-4 border-success/20 bg-success/5">
                  <div className="flex justify-between items-center">
                    <div className="flex items-center gap-3">
                      <div className="w-10 h-10 rounded-lg bg-success/20 flex items-center justify-center border border-success/30">
                        <CheckCircle2 className="w-5 h-5 text-success" />
                      </div>
                      <div>
                        <p className="font-semibold text-sm text-foreground">Transfer Complete</p>
                        <p className="text-xs text-muted-foreground">Just now</p>
                      </div>
                    </div>
                  </div>
                </Card>
              ) : (
                <EmptyState 
                  icon={<CheckCircle2 className="w-8 h-8 opacity-50" />}
                  title="No completed transfers"
                  description="Successfully finished operations will be listed here"
                  className="opacity-60"
                />
              )}
            </motion.div>
          )}

          {activeTab === 'failed' && (
            <motion.div
              initial={{ opacity: 0, x: -10 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 10 }}
              className="space-y-3"
            >
              {uploadState.uploadStatus === 'error' ? (
                <Card className="p-4 border-destructive/20 bg-destructive/5">
                  <div className="flex justify-between items-center">
                    <div className="flex items-center gap-3">
                      <div className="w-10 h-10 rounded-lg bg-destructive/20 flex items-center justify-center border border-destructive/30">
                        <XCircle className="w-5 h-5 text-destructive" />
                      </div>
                      <div>
                        <p className="font-semibold text-sm text-foreground">Transfer Failed</p>
                        <p className="text-xs text-destructive">Network error</p>
                      </div>
                    </div>
                    <Button variant="outline" size="sm" className="h-8 text-xs border-destructive/50 text-destructive hover:bg-destructive/10">
                      Retry
                    </Button>
                  </div>
                </Card>
              ) : (
                <EmptyState 
                  icon={<XCircle className="w-8 h-8 opacity-50" />}
                  title="No failed transfers"
                  description="Failed transfers will appear here"
                  className="opacity-60"
                />
              )}
            </motion.div>
          )}

          {activeTab === 'queued' && (
            <motion.div
              initial={{ opacity: 0, x: -10 }}
              animate={{ opacity: 1, x: 0 }}
              exit={{ opacity: 0, x: 10 }}
              className="opacity-60"
            >
              <EmptyState 
                icon={<Clock className="w-8 h-8 opacity-50" />}
                title="Queue is empty"
                description="Pending transfers will be shown here"
              />
            </motion.div>
          )}
        </AnimatePresence>
      </div>
    </div>
  );
}
