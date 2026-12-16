import { HardDrive } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';

/**
 * The drive the phone serves: a portable SSD beside the phone, joined by a USB-C cable from the phone's bottom edge.
 * Drawn in px from the phone's measured size; the cable pulses while files move. Hidden on phones (the hero stacks).
 */
const CARD_W = 168;
const GAP = 34;

export function DriveTether({ live, moving }: { live: boolean; moving: boolean }) {
  const ref = useRef<HTMLDivElement>(null);
  const [box, setBox] = useState({ w: 0, h: 0 });

  useEffect(() => {
    const spot = ref.current?.parentElement;
    if (!spot) return;
    const measure = () => setBox({ w: spot.offsetWidth, h: spot.offsetHeight });
    const ro = new ResizeObserver(measure);
    ro.observe(spot);
    measure();
    return () => ro.disconnect();
  }, []);

  const { w, h } = box;
  const left = CARD_W + GAP; // svg x of the spot's left edge
  const sx = left + w / 2; // the phone's port
  const cardTop = h * 0.74;
  const cy = cardTop + 30; // the card's port
  const path = `M ${sx} ${h - 6} L ${sx} ${h + 10} C ${sx} ${h + 46}, ${CARD_W + 70} ${h + 40}, ${CARD_W + 40} ${cy + 26} S ${CARD_W + 14} ${cy}, ${CARD_W - 2} ${cy}`;

  return (
    <div ref={ref} aria-hidden className="pointer-events-none absolute inset-0 hidden md:block">
      {w > 0 && (
        <>
          <svg className="absolute overflow-visible" style={{ left: -left, top: 0, width: left + w / 2 + 4, height: h + 60 }}>
            <path d={path} fill="none" stroke="var(--gs-text)" strokeWidth={5} strokeLinecap="round" />
            <path d={path} fill="none" stroke={live ? 'var(--gs-primary)' : 'var(--gs-text-3)'} strokeWidth={2} strokeLinecap="round"
              strokeDasharray={moving ? '6 10' : undefined} className={moving ? 'en-cable-flow' : undefined} />
          </svg>
          <div className="en-device absolute flex items-center gap-2.5 rounded-lg px-3 py-2.5" style={{ left: -left, top: cardTop, width: CARD_W }}>
            <span className="grid size-9 shrink-0 place-items-center rounded-md bg-gs-text text-gs-bg"><HardDrive className="size-5" /></span>
            <span className="min-w-0 leading-tight">
              <span className="block truncate text-[12.5px] font-semibold">Portable SSD</span>
              <span className="mt-0.5 flex items-center gap-1 font-mono text-[10.5px] text-gs-text-2">
                <span className={`size-1.5 rounded-full ${live ? 'bg-gs-success' : 'bg-gs-text-3'}`} />
                {moving ? 'reading…' : live ? 'online' : 'plugged in'}
              </span>
            </span>
          </div>
        </>
      )}
    </div>
  );
}
