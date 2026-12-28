import { ChevronDown } from 'lucide-react';

/** A long page on a phone: its parts, folded away until somebody wants to jump. Wider screens show them beside the text. */
export function OnThisPage({ parts }: { parts: { id: string; title: string }[] }) {
  return (
    <details className="en-toc">
      <summary>On this page<ChevronDown aria-hidden className="size-5" /></summary>
      <nav aria-label="On this page"><ul>{parts.map((p) => <li key={p.id}><a href={`#${p.id}`}>{p.title}</a></li>)}</ul></nav>
    </details>
  );
}
