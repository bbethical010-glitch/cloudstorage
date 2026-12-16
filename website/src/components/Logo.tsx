/** The app icon: the Weather element's "on" state on graphite (same geometry as ui/public/favicon.svg). */
export function LogoMark({ className }: { className?: string }) {
  const rays = Array.from({ length: 8 }, (_, i) => (
    <line key={i} x1="66" y1="27" x2="66" y2="16" stroke="#F0F0ED" strokeWidth="8" strokeLinecap="round" transform={`rotate(${i * 45} 66 62)`} />
  ));
  return (
    <svg viewBox="18 18 72 72" className={className} aria-hidden>
      <rect x="18.5" y="18.5" width="71" height="71" rx="15.5" fill="#222629" stroke="#F0F0ED" strokeOpacity="0.14" />
      <g transform="translate(19.52 24.71) scale(0.33)">
        {rays}
        <circle cx="66" cy="62" r="24" fill="#E9BE4C" stroke="#F0F0ED" strokeWidth="5" />
        <path transform="translate(14 40)" d="M144 120H56a32 32 0 0 1-2-64A40 40 0 0 1 136 64a28 28 0 0 1 8 56z" fill="#222629" stroke="#F0F0ED" strokeWidth="5" strokeLinejoin="round" />
      </g>
    </svg>
  );
}
