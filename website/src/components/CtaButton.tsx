import { ArrowUpRight } from 'lucide-react';

/** Graphite with a red arrow tile; on hover the red fills the button and the label rolls to its second line. */
export function CtaButton({ href, label, hoverLabel, size = 'md', className = '' }: {
  href: string; label: string; hoverLabel: string; size?: 'md' | 'sm'; className?: string;
}) {
  return (
    <a href={href} className={`en-cta group ${size === 'sm' ? 'en-cta-sm' : ''} ${className}`.trim()}>
      <span aria-hidden className="en-cta-fill" />
      <span className="en-cta-labels">
        <span className="en-cta-label en-cta-label-rest">{label}</span>
        <span aria-hidden className="en-cta-label en-cta-label-hover">{hoverLabel}</span>
      </span>
      <span aria-hidden className="en-cta-tile"><ArrowUpRight className="en-cta-arrow" strokeWidth={2.4} /></span>
    </a>
  );
}
