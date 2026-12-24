import { FOUNDER } from '../config';
import { link } from '../lib/paths';

/** The founder's photo, or, until there is one, a small drawn stand-in that doesn't pretend to be a likeness. */
export function FounderPicture() {
  return (
    <figure className="m-0">
      <div className="aspect-[4/5] overflow-hidden rounded-lg border-2 border-[#222629] bg-[#D9E5F4] shadow-[8px_8px_0_var(--gs-hard-shadow)]">
        {FOUNDER.photo ? <img src={link(FOUNDER.photo)} alt={FOUNDER.name} width={800} height={1000} loading="lazy" className="size-full object-cover" />
          : <svg viewBox="0 0 400 500" aria-hidden className="size-full" stroke="#222629" strokeWidth="6" strokeLinejoin="round" strokeLinecap="round"><circle cx="300" cy="110" r="52" fill="#D7A928" /><path d="M-10 420q90-70 200-40t230-50v190H-10z" fill="#16834A" /><path d="M70 520a130 130 0 0 1 260 0z" fill="#C9362B" /><circle cx="200" cy="290" r="78" fill="#fff" /><circle cx="176" cy="284" r="5" fill="#222629" /><circle cx="224" cy="284" r="5" fill="#222629" /><path d="M176 318q24 20 48 0" fill="none" /></svg>}
      </div>
      {!FOUNDER.photo && import.meta.env.DEV && <figcaption className="en-blank mt-4">Your photo goes here (src/config.ts)</figcaption>}
    </figure>
  );
}
