import { useEffect, useRef, useState } from 'react';
import { formatSize } from './formatSize';
import { isTransferInFlight, type TransferBatch, type TransferRecord } from './transferStore';

/**
 * How fast files are moving, measured in this browser from the bytes the transfers report: the bytes moved over the
 * last few seconds divided by the time. Nothing is shown until there is a second of data, and it shows nothing once
 * nothing is moving (the Transfers page then says "Not measured yet").
 */
export interface SpeedSample { at: number; bytes: number }

export const SPEED_WINDOW_MS = 4_000;
const MIN_SPAN_MS = 1_000;

/** Bytes per second over the samples inside the window ending at [now], or null when there is too little to say. */
export function bytesPerSecond(samples: readonly SpeedSample[], now: number, windowMs = SPEED_WINDOW_MS): number | null {
  const recent = samples.filter(sample => now - sample.at <= windowMs);
  if (recent.length < 2) return null;
  const first = recent[0], last = recent[recent.length - 1];
  const span = Math.max(now, last.at) - first.at;
  if (span < MIN_SPAN_MS) return null;
  return Math.max(0, (last.bytes - first.bytes) * 1000 / span);
}

export function formatSpeed(rate: number): string {
  return `${formatSize(Math.round(rate))}/s`;
}

/** All bytes moved by this visit's transfers (finished ones keep their count, so the total only grows). */
function movedBytes(transfers: readonly TransferRecord[]): number {
  return transfers.reduce((sum, record) => sum + Math.max(0, record.bytesTransferred), 0);
}

/**
 * The current speed as text ("4.2 MB/s"), or undefined when nothing is moving or it is not known yet. The phone confirms
 * a file part by part, so until the first part arrives the speed is unknown, not "0 bytes/s". Files sent together are
 * measured as one, across the moments between two files.
 */
export function useTransferSpeed(transfers: readonly TransferRecord[], batches: readonly TransferBatch[] = []): string | undefined {
  const samples = useRef<SpeedSample[]>([]);
  const [speed, setSpeed] = useState<string | undefined>(undefined);
  const moving = transfers.some(record => isTransferInFlight(record.status)) || batches.some(batch => !batch.ended);
  const startedAt = useRef(0);
  const total = movedBytes(transfers);
  const totalRef = useRef(total);
  totalRef.current = total;

  useEffect(() => {
    const now = Date.now();
    const list = samples.current;
    // Clearing the history lowers the total: start measuring again rather than report a negative speed.
    if (list.length > 0 && total < list[list.length - 1].bytes) { list.length = 0; startedAt.current = total; }
    list.push({ at: now, bytes: total });
    while (list.length > 0 && now - list[0].at > SPEED_WINDOW_MS * 2) list.shift();
  }, [total]);

  useEffect(() => {
    if (!moving) { samples.current = []; setSpeed(undefined); return; }
    // The starting point: a new transfer begins at 0 bytes, which does not change the total, so nothing else records it.
    samples.current = [{ at: Date.now(), bytes: totalRef.current }];
    startedAt.current = totalRef.current;
    // Re-measured every second, so a stalled transfer shows its speed falling rather than the last fast figure.
    const tick = () => {
      const now = Date.now();
      const list = samples.current;
      if (list.length > 0 && now - list[list.length - 1].at > 0) {
        // Nothing new arrived since the last sample: the bytes stood still until now.
        const rate = bytesPerSecond([...list, { at: now, bytes: list[list.length - 1].bytes }], now);
        setSpeed(rate === null || totalRef.current === startedAt.current ? undefined : formatSpeed(rate));
      }
    };
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [moving]);

  return moving ? speed : undefined;
}
