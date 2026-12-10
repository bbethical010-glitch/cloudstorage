const numberFmt = new Intl.NumberFormat(undefined);
const compactFmt = new Intl.NumberFormat(undefined, { notation: 'compact', maximumFractionDigits: 1 });
const timeFmt = new Intl.DateTimeFormat(undefined, { hour: '2-digit', minute: '2-digit' });
const dayTimeFmt = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' });
const dayFmt = new Intl.DateTimeFormat(undefined, { month: 'short', day: 'numeric' });
const fullFmt = new Intl.DateTimeFormat(undefined, { dateStyle: 'medium', timeStyle: 'medium' });

export const fmtInt = (n: number | null | undefined) => (n === null || n === undefined ? '—' : numberFmt.format(n));
export const fmtCompact = (n: number | null | undefined) =>
  n === null || n === undefined ? '—' : Math.abs(n) < 10_000 ? numberFmt.format(n) : compactFmt.format(n);

export function fmtBytes(n: number | null | undefined): string {
  if (n === null || n === undefined) return '—';
  const units = ['B', 'KB', 'MB', 'GB', 'TB'];
  let v = n;
  let i = 0;
  while (v >= 1000 && i < units.length - 1) {
    v /= 1000;
    i++;
  }
  return `${v >= 100 || i === 0 ? Math.round(v) : v.toFixed(1)} ${units[i]}`;
}

export function fmtMs(ms: number | null | undefined): string {
  if (ms === null || ms === undefined) return '—';
  return ms >= 1000 ? `${(ms / 1000).toFixed(ms >= 10_000 ? 0 : 1)} s` : `${Math.round(ms)} ms`;
}

export function fmtPct(v: number | null | undefined, digits = 1): string {
  if (v === null || v === undefined) return '—';
  const pct = v * 100;
  return `${pct === 100 ? '100' : pct.toFixed(digits)}%`;
}

export const fmtTime = (t: number) => timeFmt.format(t);
export const fmtDayTime = (t: number | string) => dayTimeFmt.format(typeof t === 'string' ? Date.parse(t) : t);
export const fmtDay = (t: number) => dayFmt.format(t);
export const fmtFull = (t: number | string) => fullFmt.format(typeof t === 'string' ? Date.parse(t) : t);

export function fmtAgo(t: number | string | null | undefined, now = Date.now()): string {
  if (t === null || t === undefined) return 'never';
  const ms = now - (typeof t === 'string' ? Date.parse(t) : t);
  if (Number.isNaN(ms)) return '—';
  const future = ms < 0;
  const s = Math.abs(ms) / 1000;
  const out = s < 45 ? 'just now' : s < 90 ? '1 min' : s < 3600 ? `${Math.round(s / 60)} min` : s < 86400 ? `${Math.round(s / 3600)} h` : `${Math.round(s / 86400)} d`;
  if (out === 'just now') return out;
  return future ? `in ${out}` : `${out} ago`;
}

export const timeZoneLabel = Intl.DateTimeFormat().resolvedOptions().timeZone;
