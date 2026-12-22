import type React from 'react';
import { useEffect, useRef, useState } from 'react';

/** How a card or row was chosen: Shift extends from the last one, Cmd or Ctrl adds this one. */
export interface PickKeys { shiftKey: boolean; metaKey: boolean; ctrlKey: boolean }

const HOLD_MS = 450;
const HOLD_SLOP_PX = 10;

/**
 * Click and hold behaviour of a card. A tap or click goes to [onActivate]; holding a finger on it goes to [onHold], as in
 * phone galleries, and the tap that ends the hold is swallowed.
 */
export function useHold(onActivate: (keys: PickKeys) => void, onHold: () => void) {
  const timer = useRef<number | undefined>(undefined);
  const start = useRef<{ x: number; y: number } | null>(null);
  const held = useRef(false);
  const cancel = () => { window.clearTimeout(timer.current); start.current = null; };
  useEffect(() => cancel, []);
  return {
    onPointerDown: (event: React.PointerEvent) => {
      held.current = false;
      if (event.pointerType === 'mouse' || !event.isPrimary) return;
      start.current = { x: event.clientX, y: event.clientY };
      window.clearTimeout(timer.current);
      timer.current = window.setTimeout(() => { held.current = true; start.current = null; onHold(); navigator.vibrate?.(15); }, HOLD_MS);
    },
    onPointerMove: (event: React.PointerEvent) => {
      if (start.current && Math.hypot(event.clientX - start.current.x, event.clientY - start.current.y) > HOLD_SLOP_PX) cancel();
    },
    onPointerUp: cancel,
    onPointerCancel: cancel,
    // Android's own long-press menu would cover the choice just made.
    onContextMenu: (event: React.MouseEvent) => { if (held.current || start.current) event.preventDefault(); },
    onClick: (event: React.MouseEvent) => {
      if (held.current) { held.current = false; return; }
      onActivate(event);
    },
    // Shift-click would otherwise paint the page's text as selected.
    onMouseDown: (event: React.MouseEvent) => { if (event.shiftKey) event.preventDefault(); },
  };
}

/** True where the sidebar has room beside the files. Below it (phones either way up, small tablets) it is a drawer. */
export function useWideScreen(): boolean {
  const query = '(min-width: 1024px)';
  const [wide, setWide] = useState(() => typeof window.matchMedia !== 'function' || window.matchMedia(query).matches);
  useEffect(() => {
    const media = window.matchMedia(query);
    const update = () => setWide(media.matches);
    update();
    media.addEventListener('change', update);
    return () => media.removeEventListener('change', update);
  }, []);
  return wide;
}
