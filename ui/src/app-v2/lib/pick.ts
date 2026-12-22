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

/** Pressing one of these starts what it does, never a drag. */
const CONTROLS = 'button, a, input, label, select, textarea, [contenteditable]';
const DRAG_SLOP_PX = 6;
const EDGE_PX = 70;

/**
 * Dragging the mouse across cards or rows chooses the ones it touches, starting on a card or between them. Ctrl, Cmd or
 * Shift adds to what is chosen; Esc puts it back as it was. The page scrolls when the pointer nears its top or bottom.
 * Items are the elements with `data-pick-id`. Mouse only: a finger's drag scrolls, and holding chooses ([useHold]).
 */
export function useDragSelect(chosen: ReadonlySet<string>, onChoose: (ids: Set<string>) => void) {
  const live = useRef({ chosen, onChoose });
  live.current = { chosen, onChoose };
  const stop = useRef<(() => void) | null>(null);
  useEffect(() => () => stop.current?.(), []);
  return (event: React.PointerEvent<HTMLElement>) => {
    if (event.pointerType !== 'mouse' || event.button !== 0 || (event.target as Element).closest(CONTROLS)) return;
    stop.current?.();
    const area = event.currentTarget;
    const before = new Set(live.current.chosen);
    const kept = event.shiftKey || event.ctrlKey || event.metaKey ? before : new Set<string>();
    // Kept in page coordinates, so the start stays put while the page scrolls.
    const from = { x: event.clientX + window.scrollX, y: event.clientY + window.scrollY };
    let at = { x: event.clientX, y: event.clientY };
    let box: HTMLDivElement | null = null;
    let frame = 0;
    let last = '';
    const draw = () => {
      if (!box) return;
      const x = from.x - window.scrollX, y = from.y - window.scrollY;
      const left = Math.min(x, at.x), top = Math.min(y, at.y), right = Math.max(x, at.x), bottom = Math.max(y, at.y);
      Object.assign(box.style, { left: `${left}px`, top: `${top}px`, width: `${right - left}px`, height: `${bottom - top}px` });
      const touched = [...area.querySelectorAll<HTMLElement>('[data-pick-id]')].filter(item => {
        const r = item.getBoundingClientRect();
        return r.left < right && r.right > left && r.top < bottom && r.bottom > top;
      }).map(item => item.dataset.pickId!);
      const ids = new Set([...kept, ...touched]);
      const now = [...ids].join('\n');
      if (now !== last) { last = now; live.current.onChoose(ids); }
      const speed = at.y < EDGE_PX ? at.y - EDGE_PX : Math.max(0, at.y - (window.innerHeight - EDGE_PX));
      const was = window.scrollY;
      if (speed) window.scrollBy(0, Math.max(-24, Math.min(24, speed / 3)));
      frame = window.scrollY === was ? 0 : requestAnimationFrame(draw);
    };
    const redraw = () => { if (!frame) frame = requestAnimationFrame(draw); };
    const move = (moved: PointerEvent) => {
      at = { x: moved.clientX, y: moved.clientY };
      if (!box) {
        if (Math.hypot(at.x + window.scrollX - from.x, at.y + window.scrollY - from.y) < DRAG_SLOP_PX) return;
        box = document.createElement('div');
        box.dataset.testid = 'drag-box';
        box.className = 'pointer-events-none fixed z-30 rounded-[3px] border-2 border-gs-outline bg-gs-secondary/25';
        document.body.append(box);
        document.body.style.userSelect = 'none';
        window.getSelection()?.removeAllRanges();
      }
      redraw();
    };
    const end = (swallowClick: boolean) => {
      cancelAnimationFrame(frame);
      if (box && swallowClick) {
        // Letting go also clicks whatever is there, which would open that file.
        const swallow = (click: MouseEvent) => { click.stopPropagation(); click.preventDefault(); };
        window.addEventListener('click', swallow, { capture: true, once: true });
        window.setTimeout(() => window.removeEventListener('click', swallow, { capture: true }), 0);
      }
      box?.remove();
      box = null;
      document.body.style.userSelect = '';
      window.removeEventListener('pointermove', move);
      window.removeEventListener('pointerup', up);
      window.removeEventListener('pointercancel', leave);
      window.removeEventListener('blur', leave);
      window.removeEventListener('scroll', redraw);
      window.removeEventListener('keydown', key, { capture: true });
      stop.current = null;
    };
    const up = (released: PointerEvent) => {
      at = { x: released.clientX, y: released.clientY };
      if (box) { cancelAnimationFrame(frame); draw(); }
      end(true);
    };
    const leave = () => end(false);
    const key = (pressed: KeyboardEvent) => {
      if (pressed.key !== 'Escape' || !box) return;
      pressed.stopPropagation();
      live.current.onChoose(before);
      end(false);
      // The button is still down: the click it ends with must not open anything either.
      const swallow = (click: MouseEvent) => { click.stopPropagation(); click.preventDefault(); };
      window.addEventListener('click', swallow, { capture: true, once: true });
      window.addEventListener('pointerup', () => window.setTimeout(() => window.removeEventListener('click', swallow, { capture: true }), 0), { once: true });
    };
    stop.current = () => end(false);
    window.addEventListener('pointermove', move);
    window.addEventListener('pointerup', up);
    window.addEventListener('pointercancel', leave);
    window.addEventListener('blur', leave);
    window.addEventListener('scroll', redraw);
    window.addEventListener('keydown', key, { capture: true });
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
