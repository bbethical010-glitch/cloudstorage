import { SOCIALS } from '../config';
import { SocialIcon } from './SocialIcons';

/** The owner's profiles. While an address is missing, only the local dev server shows its place. */
export function Socials({ className = '' }: { className?: string }) {
  const shown = SOCIALS.filter((s) => s.href || import.meta.env.DEV);
  if (!shown.length) return null;
  return (
    <ul className={`flex flex-wrap gap-2.5 ${className}`} aria-label="Social media">
      {shown.map((s) => <li key={s.id}>{s.href
        ? <a href={s.href} target="_blank" rel="me noopener" className="en-btn en-btn-sm"><SocialIcon id={s.id} className="size-5" />{s.name}</a>
        : <span className="en-blank" title="Add the address in src/config.ts"><SocialIcon id={s.id} className="size-5" />{s.name}: to add</span>}</li>)}
    </ul>
  );
}
