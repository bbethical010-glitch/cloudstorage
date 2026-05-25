import { motion } from "motion/react";
import { AlertTriangle, RefreshCw } from "lucide-react";
import { Button } from "../ui/button";

interface NodeOfflineOverlayProps {
  onRetry: () => void;
}

export function NodeOfflineOverlay({ onRetry }: NodeOfflineOverlayProps) {
  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      className="fixed inset-0 z-[200] flex flex-col items-center justify-center bg-[#0B1220]/95 backdrop-blur-xl p-6"
    >
      <div className="relative flex items-center justify-center mb-8">
        <div className="absolute inset-0 bg-red-500/20 blur-3xl rounded-full" />
        <div className="w-20 h-20 bg-gradient-to-br from-red-500/20 to-orange-500/20 border border-red-500/30 rounded-2xl flex items-center justify-center shadow-2xl relative z-10">
          <AlertTriangle className="w-10 h-10 text-red-500" />
        </div>
      </div>
      
      <h1 className="text-3xl font-bold text-white mb-4 tracking-tight text-center">
        Connection Lost
      </h1>
      
      <p className="text-[#9CA3AF] text-center max-w-md leading-relaxed mb-8">
        The connection to the remote node has been lost. The host application may have been closed or the network connection dropped.
      </p>

      <Button
        onClick={onRetry}
        className="bg-red-500 hover:bg-red-600 text-white border-none rounded-xl px-8 h-12 text-sm font-semibold transition-all shadow-lg shadow-red-500/25"
      >
        <RefreshCw className="w-4 h-4 mr-2" />
        Attempt Reconnection
      </Button>
    </motion.div>
  );
}
