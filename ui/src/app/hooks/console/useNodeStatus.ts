import { useState, useRef, useEffect, useCallback } from "react";
import { fetchJson } from "../../lib/apiUtils";

/**
 * Hook for intelligent node status polling.
 * Prevents flickering to 'offline' on single-request timeouts.
 */
export function useNodeStatus(shareCode: string, intervalMs = 5000) {
  const [isOnline, setIsOnline] = useState(true);
  const [lastCheck, setLastCheck] = useState(Date.now());
  const failureCount = useRef(0);
  const onlineRef = useRef(true);
  const MAX_FAILURES = 2;

  const checkStatus = useCallback(async (forceTimestampUpdate = false) => {
    if (!shareCode) return;
    const checkedAt = Date.now();
    let nextOnline = onlineRef.current;

    try {
      const data = await fetchJson<{ online: boolean }>(`/api/node/${shareCode}/status`);
      if (data.online) {
        nextOnline = true;
        failureCount.current = 0;
      } else {
        failureCount.current++;
        if (failureCount.current >= MAX_FAILURES) {
          nextOnline = false;
        }
      }
    } catch (err) {
      failureCount.current++;
      if (failureCount.current >= MAX_FAILURES) {
        if (onlineRef.current) {
          console.error("Node status check failed repeatedly", err);
        }
        nextOnline = false;
      }
    }

    if (nextOnline !== onlineRef.current) {
      onlineRef.current = nextOnline;
      setIsOnline(nextOnline);
      setLastCheck(checkedAt);
      return;
    }

    if (forceTimestampUpdate || !nextOnline) {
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
        onlineRef.current = nextOnline;
        
        if (debounceTimer) {
          clearTimeout(debounceTimer);
          debounceTimer = null;
        }

        if (nextOnline) {
          // Immediately set online if true
          setIsOnline(true);
          failureCount.current = 0;
        } else {
          // Delay marking as offline to mask transient reconnects (e.g. Render waking up)
          debounceTimer = setTimeout(() => {
            setIsOnline(false);
            failureCount.current = MAX_FAILURES;
          }, 5000);
        }
      }
    };
    window.addEventListener('agent-status', handleAgentStatus);

    void checkStatus(true);
    const timer = setInterval(() => {
      void checkStatus();
    }, intervalMs);

    return () => {
      clearInterval(timer);
      window.removeEventListener('agent-status', handleAgentStatus);
    };
  }, [checkStatus, intervalMs, shareCode]);

  const forceCheckStatus = useCallback(() => checkStatus(true), [checkStatus]);

  return {
    isOnline,
    checkStatus: forceCheckStatus,
    lastCheck,
  };
}
