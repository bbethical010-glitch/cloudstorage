import { motion } from "motion/react";
import { AlertTriangle, RefreshCw, ServerCrash, Clock, ShieldAlert } from "lucide-react";
import { Button } from "../ui/button";

interface NodeOfflineOverlayProps {
  onRetry: () => void;
  statusState: 'NODE_OFFLINE' | 'RELAY_DOWN' | 'SESSION_EXPIRED' | 'AUTH_FAILED' | 'NODE_UNREACHABLE' | 'CONNECTING' | 'ONLINE';
}

export function NodeOfflineOverlay({ onRetry, statusState }: NodeOfflineOverlayProps) {
  let title = "Connection Lost";
  let message = "The connection to the remote node has been lost. The host application may have been closed or the network connection dropped.";
  let Icon = AlertTriangle;

  if (statusState === 'RELAY_DOWN') {
    title = "Relay Service Unavailable";
    message = "The infrastructure relay service is currently unreachable. The node's status is unknown. Will retry automatically.";
    Icon = ServerCrash;
  } else if (statusState === 'SESSION_EXPIRED') {
    title = "Session Expired";
    message = "Your session has expired. Please log in again to continue accessing this node.";
    Icon = Clock;
  } else if (statusState === 'AUTH_FAILED') {
    title = "Authentication Failed";
    message = "Your credentials are no longer valid. Please re-authenticate.";
    Icon = ShieldAlert;
  } else if (statusState === 'NODE_UNREACHABLE') {
    title = "Node Unreachable";
    message = "The node is disconnected from the relay. Please wait for the host device to reconnect.";
    Icon = AlertTriangle;
  }

  return (
    <motion.div
      initial={{ opacity: 0 }}
      animate={{ opacity: 1 }}
      exit={{ opacity: 0 }}
      className="fixed inset-0 z-[200] flex flex-col items-center justify-center bg-[var(--color-cream-paper)] backdrop-blur-xl p-6 overflow-y-auto max-w-full"
    >
      <div className="relative flex items-center justify-center mb-8">
        <div className="absolute inset-0 bg-[var(--color-coral-sketch)]/20 blur-3xl rounded-full" />
        <div className="w-20 h-20 bg-gradient-to-br from-[var(--color-coral-sketch)]/20 to-[var(--color-duck-bill-orange)]/20 border border-[var(--color-coral-sketch)]/30 rounded-2xl flex items-center justify-center shadow-[var(--color-charcoal-ink)_-6px_6px_0px_0px] relative z-10">
          <Icon className="w-10 h-10 text-[var(--color-coral-sketch)]" />
        </div>
      </div>

      <h1 className="text-3xl font-bold text-[var(--color-charcoal-ink)] mb-4 tracking-tight text-center">
        {title}
      </h1>

      <p className="text-[var(--color-charcoal-ink)]/80 text-center max-w-md leading-relaxed mb-8">
        {message}
      </p>

      {statusState !== 'RELAY_DOWN' && (
        <Button
          variant="destructive"
          onClick={onRetry}
          className="rounded-xl px-8 h-12 text-sm font-semibold transition-all shadow-lg shadow-[var(--color-coral-sketch)]/25"
        >
          <RefreshCw className="w-4 h-4 mr-2" />
          Attempt Reconnection
        </Button>
      )}
      {statusState === 'RELAY_DOWN' && (
        <p className="text-[var(--color-duck-bill-orange)] font-medium animate-pulse">
          Waiting for infrastructure recovery...
        </p>
      )}
    </motion.div>
  );
}
