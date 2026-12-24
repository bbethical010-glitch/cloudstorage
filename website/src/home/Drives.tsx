export type DriveKind = 'pen' | 'ssd' | 'hdd' | 'sd';
const L = { stroke: '#222629', strokeWidth: 4, strokeLinejoin: 'round' as const, strokeLinecap: 'round' as const };

/** The four things people plug in, drawn from the same flat shapes as everything else. Plug or contacts point left. */
export function DriveArt({ kind }: { kind: DriveKind }) {
  switch (kind) {
    case 'pen': return (
      <svg viewBox="0 0 140 80" aria-hidden><rect x="8" y="24" width="34" height="32" fill="#F0F0ED" {...L} /><rect x="17" y="31" width="9" height="6" fill="#222629" /><rect x="17" y="43" width="9" height="6" fill="#222629" /><rect x="40" y="14" width="90" height="52" rx="9" fill="#C9362B" {...L} /><circle cx="112" cy="40" r="7" fill="#E9BE4C" {...L} strokeWidth={3} /><path d="M56 32h30M56 46h18" fill="none" {...L} stroke="#F0F0ED" /></svg>);
    case 'ssd': return (
      <svg viewBox="0 0 140 80" aria-hidden><path d="M8 40h26" fill="none" {...L} strokeWidth={9} /><rect x="32" y="10" width="98" height="60" rx="12" fill="#315F9E" {...L} /><path d="M50 56h40" fill="none" {...L} stroke="#fff" /><circle cx="110" cy="28" r="5" fill="#E9BE4C" /></svg>);
    case 'hdd': return (
      <svg viewBox="0 0 140 80" aria-hidden><path d="M6 40h30" fill="none" {...L} strokeWidth={9} /><rect x="34" y="5" width="96" height="70" rx="7" fill="#F0F0ED" {...L} /><circle cx="76" cy="40" r="25" fill="#D7A928" {...L} /><circle cx="76" cy="40" r="6" fill="#222629" /><path d="M118 62L92 46" fill="none" {...L} strokeWidth={6} /></svg>);
    case 'sd': return (
      <svg viewBox="0 0 140 80" aria-hidden><path d="M34 6h76v68H34V62l-8-8V14z" fill="#7552A3" {...L} /><path d="M40 16h14M40 27h14M40 38h14M40 49h14" fill="none" {...L} stroke="#E9BE4C" strokeWidth={5} /><rect x="66" y="18" width="34" height="44" rx="3" fill="#F0F0ED" {...L} strokeWidth={3} /></svg>);
  }
}
