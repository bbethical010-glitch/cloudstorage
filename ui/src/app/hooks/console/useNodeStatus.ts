import { useState, useRef, useEffect, useCallback } from "react";
import { consoleFetch, ApiError } from "../../lib/apiUtils";

export type NodeStatusState = 'CONNECTING' | 'ONLINE' | 'NODE_OFFLINE' | 'RELAY_DOWN' | 'SESSION_EXPIRED' | 'AUTH_FAILED' | 'NODE_UNREACHABLE';

/**
 * Hook for intelligent node status polling.
 * Prevents flickering to 'offline' on single-request timeouts.
 * Includes a circuit breaker for relay outages.
 */
export function useNodeStatus(shareCode: string) {
  const [statusState, setStatusState] = useState<NodeStatusState>('CONNECTING');
  const [lastCheck, setLastCheck] = useState(Date.now());
  const relayFailureCount = useRef(0);
  const statusRef = useRef<NodeStatusState>('CONNECTING');
  const lastWsStatusTime = useRef(0);
  const requestSequence = useRef(0);
  
  // Dynamic polling interval (fast when normal, slow backoff when relay is down)
  const pollingIntervalMs = statusRef.current === 'RELAY_DOWN' ? 30000 : 5000;

  const checkStatus = useCallback(async (forceTimestampUpdate = false) => {
    if (!shareCode) return;
    const checkedAt = Date.now();
    const requestId = ++requestSequence.current;
    let nextStatus: NodeStatusState = statusRef.current;

    try {
      const response = await consoleFetch(`/api/node/${encodeURIComponent(shareCode)}/status`);
      if (!response.ok) throw new ApiError(response.status, response.statusText);
      const payload: unknown = await response.json();
      if (!payload || typeof payload !== 'object' || typeof (payload as { online?: unknown }).online !== 'boolean') {
        throw new ApiError(response.status, 'Invalid node status payload');
      }
      relayFailureCount.current = 0;
      nextStatus = (payload as { online: boolean }).online ? 'ONLINE' : 'NODE_OFFLINE';
    } catch (err: unknown) {
      if (requestId !== requestSequence.current) return;
      if (err instanceof ApiError) {
        if (err.status === 503 || err.status === 502) {
          relayFailureCount.current++;
          if (relayFailureCount.current >= 3) {
            nextStatus = 'RELAY_DOWN';
          }
        } else {
          relayFailureCount.current = 0;
          if (err.status === 404) nextStatus = 'NODE_OFFLINE';
          else if (err.status === 504) nextStatus = 'NODE_UNREACHABLE';
          else if (err.status === 410 || err.status === 401) {
            nextStatus = err.status === 410 ? 'SESSION_EXPIRED' : 'AUTH_FAILED';
            window.dispatchEvent(new CustomEvent('session-expired'));
          }
          else nextStatus = 'NODE_OFFLINE';
        }
      } else {
        // Network errors or fetch failures
        relayFailureCount.current++;
        if (relayFailureCount.current >= 3) {
          nextStatus = 'RELAY_DOWN';
        }
      }
    }

    if (requestId !== requestSequence.current) return;

    // Suppress status flicker if fresh WS status event was received within 10 seconds
    if (nextStatus !== 'ONLINE' && checkedAt - lastWsStatusTime.current < 10000) {
      nextStatus = 'ONLINE';
    }

    if (nextStatus !== statusRef.current) {
      statusRef.current = nextStatus;
      setStatusState(nextStatus);
      setLastCheck(checkedAt);
      return;
    }

    if (forceTimestampUpdate || nextStatus !== 'ONLINE') {
      setLastCheck(checkedAt);
    }
  }, [shareCode]);

  useEffect(() => {
    if (!shareCode) return;

    let debounceTimer: ReturnType<typeof setTimeout> | null = null;
    const handleAgentStatus = (e: Event) => {
      const detail = (e as CustomEvent).detail;
      if (typeof detail?.agentOnline === 'boolean') {
        const nextOnline = detail.agentOnline;

        if (debounceTimer) {
          clearTimeout(debounceTimer);
          debounceTimer = null;
        }

        if (nextOnline) {
          lastWsStatusTime.current = Date.now();
          statusRef.current = 'ONLINE';
          setStatusState('ONLINE');
          relayFailureCount.current = 0;
        } else {
          debounceTimer = setTimeout(() => {
             if (statusRef.current === 'ONLINE') {
               statusRef.current = 'NODE_UNREACHABLE';
               setStatusState('NODE_UNREACHABLE');
             }
          }, 5000);
        }
      }
    };
    window.addEventListener('agent-status', handleAgentStatus);

    void checkStatus(true);
    const timer = setInterval(() => {
      void checkStatus();
    }, pollingIntervalMs);

    return () => {
      clearInterval(timer);
      window.removeEventListener('agent-status', handleAgentStatus);
    };
  }, [checkStatus, pollingIntervalMs, shareCode]);

  const forceCheckStatus = useCallback(() => checkStatus(true), [checkStatus]);

  // Backward compatibility flag
  const isOnline = statusState === 'ONLINE' || statusState === 'CONNECTING';

  return {
    isOnline,
    statusState,
    checkStatus: forceCheckStatus,
    lastCheck,
  };
}
