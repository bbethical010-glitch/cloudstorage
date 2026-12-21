import { useCallback, useEffect, useState } from 'react';

/** The console's left sidebar: its width (dragged by the person) and whether it is hidden. Kept in this browser only. */
export const SIDE_NAV_DEFAULT_WIDTH = 288;
export const SIDE_NAV_MIN_WIDTH = 208;
export const SIDE_NAV_MAX_WIDTH = 480;
/** Dragging the edge further left than this hides the sidebar. */
export const SIDE_NAV_COLLAPSE_AT = 140;
const STORAGE_KEY = 'enablit.console.sidebar';

export function clampSideNavWidth(width: number): number {
  if (!Number.isFinite(width)) return SIDE_NAV_DEFAULT_WIDTH;
  return Math.round(Math.min(SIDE_NAV_MAX_WIDTH, Math.max(SIDE_NAV_MIN_WIDTH, width)));
}

interface SavedLayout { width: number; hidden: boolean }

function readSaved(): SavedLayout {
  try {
    const value = JSON.parse(localStorage.getItem(STORAGE_KEY) || 'null') as Partial<SavedLayout> | null;
    if (value && typeof value === 'object') {
      return { width: clampSideNavWidth(Number(value.width)), hidden: value.hidden === true };
    }
  } catch { /* storage unavailable or unreadable: use the defaults */ }
  return { width: SIDE_NAV_DEFAULT_WIDTH, hidden: false };
}

export interface SideNavLayout {
  width: number;
  hidden: boolean;
  setWidth: (width: number) => void;
  setHidden: (hidden: boolean) => void;
  resetWidth: () => void;
}

export function useSideNavLayout(): SideNavLayout {
  const [layout, setLayout] = useState<SavedLayout>(readSaved);
  useEffect(() => {
    try { localStorage.setItem(STORAGE_KEY, JSON.stringify(layout)); } catch { /* a convenience only */ }
  }, [layout]);
  const setWidth = useCallback((width: number) => setLayout(current => ({ ...current, width: clampSideNavWidth(width) })), []);
  const setHidden = useCallback((hidden: boolean) => setLayout(current => ({ ...current, hidden })), []);
  const resetWidth = useCallback(() => setLayout(current => ({ ...current, width: SIDE_NAV_DEFAULT_WIDTH })), []);
  return { width: layout.width, hidden: layout.hidden, setWidth, setHidden, resetWidth };
}
