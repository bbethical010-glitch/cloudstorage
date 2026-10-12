import { useEffect, useState, useRef, useCallback } from 'react';
import { consoleFetch } from '../lib/apiUtils';

export type SyncStatus = 'IDLE' | 'SYNCING' | 'SYNCED' | 'CONFLICT' | 'NEEDS_REVIEW' | 'ERROR';
export interface SyncEntry {
  path: string;
  destinationPath: string;
  status: SyncStatus;
  lastSyncTimestamp: number;
  nextSyncTimestamp: number;
  intervalHours?: number;
  errorMessage?: string | null;
}

export function useSyncStatus(baseUrl: string, getHeaders?: (extra?: Record<string,string>) => Record<string,string>) {
  const [entries, setEntries] = useState<SyncEntry[]>([]);
  const intervalRef = useRef<number | null>(null);

  const fetchStatus = useCallback(async () => {
    try {
      const res = await consoleFetch(`${baseUrl}/api/sync/status`, { headers: getHeaders ? getHeaders() : undefined });
      if (!res.ok) return;
      const data = await res.json();
      const list: SyncEntry[] = Array.isArray(data) ? data : (data.folders || []);
      setEntries(list);
    } catch (e) {
      // ignore
    }
  }, [baseUrl, getHeaders]);

  useEffect(() => {
    fetchStatus();
    intervalRef.current = window.setInterval(fetchStatus, 10000);
    return () => { if (intervalRef.current) window.clearInterval(intervalRef.current); };
  }, [fetchStatus]);

  const entriesMap = entries.reduce<Record<string, SyncEntry>>((acc, e) => { acc[e.path] = e; return acc; }, {});

  return { entries, entriesMap, refresh: fetchStatus };
}
