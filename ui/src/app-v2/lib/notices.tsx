import React, { useCallback, useEffect, useRef, useState } from 'react';
import { Toast, type ToastKind } from '../components/ui/feedback';

export interface Notice { id: number; kind: ToastKind; title: string; message?: string; actionLabel?: string; onAction?: () => void }

/** Long enough to read; a message about something that went wrong stays longer. */
const SHOWN_MS = 6_000;
const PROBLEM_SHOWN_MS = 14_000;
const MOST_AT_ONCE = 3;

/** Short messages after an action ends: "Moved 4 items to Trip". One per action, never one per file. */
export function useNotices() {
  const [notices, setNotices] = useState<readonly Notice[]>([]);
  const nextId = useRef(1);
  const timers = useRef(new Map<number, number>());
  const dismiss = useCallback((id: number) => {
    window.clearTimeout(timers.current.get(id));
    timers.current.delete(id);
    setNotices(current => current.filter(notice => notice.id !== id));
  }, []);
  const notify = useCallback((notice: Omit<Notice, 'id'>) => {
    const id = nextId.current++;
    setNotices(current => [...current, { ...notice, id }].slice(-MOST_AT_ONCE));
    timers.current.set(id, window.setTimeout(() => dismiss(id), notice.kind === 'success' ? SHOWN_MS : PROBLEM_SHOWN_MS));
  }, [dismiss]);
  const clear = useCallback(() => {
    timers.current.forEach(timer => window.clearTimeout(timer));
    timers.current.clear();
    setNotices([]);
  }, []);
  useEffect(() => clear, [clear]);
  return { notices, notify, dismiss, clear };
}

/**
 * Under the top bar, clear of the selection bar and the transfer dock at the bottom. An open file has its own buttons
 * along the top, so then they sit just above the row at its foot ([aboveFoot]).
 */
export const NoticesV2: React.FC<{ notices: readonly Notice[]; onDismiss: (id: number) => void; aboveFoot?: boolean }> = ({ notices, onDismiss, aboveFoot = false }) => notices.length === 0 ? null : (
  <div className={`pointer-events-none fixed right-3 left-3 z-[70] flex flex-col items-end gap-2.5 md:left-auto md:right-6 ${aboveFoot ? 'bottom-36 sm:bottom-24' : 'top-[4.75rem]'}`} data-testid="notices">
    {notices.map(notice => (
      <div key={notice.id} className="gs-rise-in pointer-events-auto w-full sm:w-[22rem]">
        <Toast kind={notice.kind} title={notice.title} message={notice.message} actionLabel={notice.actionLabel}
          onAction={notice.onAction && (() => { notice.onAction!(); onDismiss(notice.id); })} onClose={() => onDismiss(notice.id)} />
      </div>
    ))}
  </div>
);
