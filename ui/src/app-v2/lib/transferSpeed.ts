import { useEffect, useRef, useState } from 'react';
import { formatSize } from './formatSize';
import { isTransferInFlight, summarizeActiveTransfers, type TransferBatch, type TransferRecord } from './transferStore';

/**
 * How fast files are moving, measured in this browser from the bytes the transfers report: the bytes moved over the
 * last few seconds divided by the time, or over a longer stretch when the phone confirms parts further apart. Nothing is shown until there is a second of data, and it shows nothing once
 * nothing is moving (the Transfers page then says "Not measured yet").
 */
export interface SpeedSample { at: number; bytes: number }

export const SPEED_WINDOW_MS = 4_000;
const MIN_SPAN_MS = 1_000;

/** A slow connection is measured over this long: there the phone confirms a part every 10-15 s, often two at once. */
export const SLOW_WINDOW_MS = 30_000;
/** Fewer steps than this inside the short window say more about when parts happen to land than about the speed. */
const ENOUGH_STEPS = 3;

/**
 * Bytes per second up to [now], or null when there is too little to say. Measured over [windowMs] while parts arrive
 * often, else over [SLOW_WINDOW_MS] or since the transfer began. Counting up to now, a transfer that stalls slows down.
 */
export function bytesPerSecond(samples: readonly SpeedSample[], now: number, windowMs = SPEED_WINDOW_MS): number | null {
  if (samples.length < 2) return null;
  const total = samples[samples.length - 1].bytes;
  const recent = samples.filter(sample => now - sample.at <= windowMs);
  const steps = recent.filter((sample, i) => i > 0 && sample.bytes > recent[i - 1].bytes).length;
  const earlier = samples.filter(sample => sample.bytes < total);
  const base = steps >= ENOUGH_STEPS ? recent[0] : earlier.filter(sample => now - sample.at >= SLOW_WINDOW_MS).pop() ?? earlier[0];
  if (!base || now - base.at < MIN_SPAN_MS) return null;
  return (total - base.bytes) * 1000 / (now - base.at);
}

export function formatSpeed(rate: number): string {
  return `${formatSize(Math.round(rate))}/s`;
}

/** All bytes moved by this visit's transfers (finished ones keep their count, so the total only grows). */
function movedBytes(transfers: readonly TransferRecord[]): number {
  return transfers.reduce((sum, record) => sum + Math.max(0, record.bytesTransferred), 0);
}

/** "About 3 minutes left", in the words the phone app uses; nothing until there is a speed to go by. */
export function formatTimeLeft(bytesLeft: number, rate: number | null): string | undefined {
  if (!rate || rate <= 0 || !(bytesLeft > 0)) return undefined;
  const seconds = bytesLeft / rate;
  const minutes = Math.ceil(seconds / 60);
  if (seconds < 45) return 'Less than a minute left';
  if (minutes <= 1) return 'About a minute left';
  if (minutes < 90) return `About ${minutes} minutes left`;
  const hours = Math.round(minutes / 60);
  return hours <= 48 ? `About ${hours} hours left` : 'More than 2 days left';
}

/** The time left goes by a longer stretch than the speed. */
const TIME_LEFT_WINDOW_MS = 20_000;
/** The first few bytes say how long it took to begin, not how fast it goes. A whole part of an upload does say something. */
const FIRST_NEWS_MS = 3_000;
const ENOUGH_BYTES = 5_000_000;
/** The speed the time left goes by is kept until the measured one differs by more than this. */
const CLEARLY = 1.35;

/**
 * How long something still takes. It is measured when bytes arrive, and the speed is kept until it has clearly changed: at
 * one speed the time left only goes down, while at one that follows every step the minutes jumped up and down, up to six
 * times in one upload (phone test 2026-12-26). The apps do the same (`Trend` in TransferManager.kt).
 */
export class TimeLeft {
  private readonly samples: SpeedSample[];
  private firstNews?: number;
  private rate = 0;

  constructor(at: number, bytes: number) { this.samples = [{ at, bytes }]; }

  arrived(at: number, bytes: number): void {
    const { samples } = this;
    if (bytes <= samples[samples.length - 1].bytes) return;
    samples.push({ at, bytes });
    while (samples.length > 2 && at - samples[1].at >= TIME_LEFT_WINDOW_MS) samples.shift();
    this.firstNews ??= at;
    const moved = bytes - samples[0].bytes;
    const elapsed = at - samples[0].at;
    if (elapsed < MIN_SPAN_MS || (!this.rate && moved < ENOUGH_BYTES && at - this.firstNews < FIRST_NEWS_MS)) return;
    const measured = moved * 1000 / elapsed;
    if (!this.rate || Math.max(measured / this.rate, this.rate / measured) > CLEARLY) this.rate = measured;
  }

  /** For [bytesLeft]. Not said while nothing has arrived for a long time. */
  text(now: number, bytesLeft: number): string | undefined {
    return now - this.samples[this.samples.length - 1].at > SLOW_WINDOW_MS ? undefined : formatTimeLeft(bytesLeft, this.rate);
  }
}

/** The bytes one transfer still needs, or null when its size isn't known (a folder is packed on the way). */
function bytesToGo(record: TransferRecord): number | null {
  const total = record.totalBytes ?? 0;
  return total > 0 && record.bytesTransferred <= total ? total - record.bytesTransferred : null;
}

/** The bytes everything under way still needs, or null when the size of one of them isn't known. */
function allBytesToGo(transfers: readonly TransferRecord[], batches: readonly TransferBatch[]): number | null {
  if (transfers.some(record => isTransferInFlight(record.status) && bytesToGo(record) === null)) return null;
  const summary = summarizeActiveTransfers(transfers, batches);
  return summary ? summary.totalBytes - summary.bytesDone : null;
}

function addSample(list: SpeedSample[], sample: SpeedSample): void {
  list.push(sample);
  // One sample from before the long window stays: slow parts are measured from it.
  while (list.length > 2 && sample.at - list[1].at >= SLOW_WINDOW_MS) list.shift();
}

export interface TransferPace {
  /** "4.2 MB/s", or undefined when nothing is moving or it is not known yet. */
  speed?: string;
  /** How long everything under way still takes. */
  timeLeft?: string;
  /** The same for each file, by the id of its transfer. */
  timeLeftOf: Readonly<Record<string, string>>;
}

const NOT_KNOWN: TransferPace = { timeLeftOf: {} };

/**
 * How fast files move and how long they still take, as text. The phone confirms a file part by part, so until the first
 * part arrives the speed is unknown, not "0 bytes/s". Files sent together are measured as one, across the moments
 * between two files.
 */
export function useTransferPace(transfers: readonly TransferRecord[], batches: readonly TransferBatch[] = []): TransferPace {
  const samples = useRef<SpeedSample[]>([]);
  const all = useRef<TimeLeft | null>(null);
  const each = useRef(new Map<string, TimeLeft>());
  const [pace, setPace] = useState<TransferPace>(NOT_KNOWN);
  const moving = transfers.some(record => isTransferInFlight(record.status)) || batches.some(batch => !batch.ended);
  const startedAt = useRef(0);
  const total = movedBytes(transfers);
  const latest = useRef({ transfers, batches, total });
  latest.current = { transfers, batches, total };

  useEffect(() => {
    // Clearing the history lowers the total: start measuring again rather than report a negative speed.
    const list = samples.current;
    if (list.length > 0 && total < list[list.length - 1].bytes) { list.length = 0; startedAt.current = total; all.current = null; }
    addSample(list, { at: Date.now(), bytes: total });
    if (all.current) all.current.arrived(Date.now(), total); else all.current = new TimeLeft(Date.now(), total);
  }, [total]);

  useEffect(() => {
    const going = transfers.filter(record => record.status === 'starting' || record.status === 'active');
    const ids = new Set(going.map(record => record.id));
    // A file that waited or paused is measured anew when it goes on.
    for (const id of each.current.keys()) if (!ids.has(id)) each.current.delete(id);
    for (const record of going) {
      const known = each.current.get(record.id);
      if (known) known.arrived(Date.now(), record.bytesTransferred);
      else each.current.set(record.id, new TimeLeft(Date.now(), record.bytesTransferred));
    }
  }, [transfers]);

  useEffect(() => {
    if (!moving) { samples.current = []; all.current = null; each.current.clear(); setPace(NOT_KNOWN); return; }
    // The starting point: a new transfer begins at 0 bytes, which does not change the total, so nothing else records it.
    samples.current = [{ at: Date.now(), bytes: latest.current.total }];
    startedAt.current = latest.current.total;
    all.current = new TimeLeft(Date.now(), latest.current.total);
    // Re-measured every second, so a stalled transfer shows its speed falling rather than the last fast figure.
    const tick = () => {
      const now = Date.now();
      const list = samples.current;
      if (list.length === 0 || now <= list[list.length - 1].at) return;
      const { transfers: records, batches: groups, total: moved } = latest.current;
      const next: TransferPace & { timeLeftOf: Record<string, string> } = { timeLeftOf: {} };
      // Nothing new arrived since the last sample: the bytes stood still until now.
      const rate = bytesPerSecond([...list, { at: now, bytes: list[list.length - 1].bytes }], now);
      if (rate !== null && moved !== startedAt.current) {
        next.speed = formatSpeed(rate);
        next.timeLeft = all.current?.text(now, allBytesToGo(records, groups) ?? 0);
      }
      for (const record of records) {
        const left = record.status === 'active' ? each.current.get(record.id)?.text(now, bytesToGo(record) ?? 0) : undefined;
        if (left) next.timeLeftOf[record.id] = left;
      }
      // The same words again: nothing to draw.
      setPace(shown => JSON.stringify(shown) === JSON.stringify(next) ? shown : next);
    };
    tick();
    const timer = window.setInterval(tick, 1000);
    return () => window.clearInterval(timer);
  }, [moving]);

  return moving ? pace : NOT_KNOWN;
}
