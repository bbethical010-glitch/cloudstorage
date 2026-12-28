import { Menu, X } from 'lucide-react';
import { useEffect, useState } from 'react';
import { Logo } from '../brand/Mark';
import { link } from '../lib/paths';
import { ThemeToggle } from './ThemeToggle';

export const NAV = [
  { label: 'How it works', href: link('/how-it-works/'), page: 'how-it-works' },
  { label: 'Download', href: link('/download/'), page: 'download' },
  // Until launch day, for people who are waiting for their link. Then "Download" is enough.
  { label: 'Sign up', href: link('/get/'), page: 'get' },
  { label: 'About', href: link('/about/'), page: 'about' },
  { label: 'Help', href: link('/support/'), page: 'support' },
  { label: 'Report', href: link('/report/'), page: 'report' },
];

export function Nav({ page }: { page: string }) {
  const [open, setOpen] = useState(false); const [away, setAway] = useState(false);
  // On a small screen the bar makes room while the page is read on, and is back with the first move up.
  useEffect(() => {
    const small = window.matchMedia('(max-width: 999px)'); let last = window.scrollY;
    const onScroll = () => { const y = window.scrollY; if (Math.abs(y - last) < 8) return; setAway(small.matches && y > last && y > 120); last = y; };
    window.addEventListener('scroll', onScroll, { passive: true }); return () => window.removeEventListener('scroll', onScroll);
  }, []);
  useEffect(() => {
    if (!open) return;
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setOpen(false); };
    const wide = window.matchMedia('(min-width: 1000px)'); const onWide = () => { if (wide.matches) setOpen(false); };
    window.addEventListener('keydown', onKey); wide.addEventListener('change', onWide);
    return () => { window.removeEventListener('keydown', onKey); wide.removeEventListener('change', onWide); };
  }, [open]);
  const items = (className: string) => NAV.map((l) => <li key={l.label}><a href={l.href} aria-current={l.page && l.page === page ? 'page' : undefined} onClick={() => setOpen(false)} className={className}>{l.label}</a></li>);
  return (
    <header className="en-nav en-frame" data-away={(away && !open) || undefined}>
      <a href="#main" className="en-skip">Skip to content</a>
      <nav aria-label="Main" className="en-nav-bar en-container">
        <a href={link('/')} aria-label="Enablit, home" className="flex min-h-11 items-center rounded-md"><Logo /></a>
        <ul className="mx-auto hidden items-center gap-1 min-[1000px]:flex">{items('en-nav-link')}</ul>
        <div className="ml-auto flex items-center gap-1.5 min-[1000px]:ml-0">
          <ThemeToggle />
          <a href={link('/download/')} className="en-btn en-btn-red en-btn-sm max-[1000px]:!hidden">Get Enablit</a>
          <button type="button" aria-expanded={open} aria-controls="en-menu" aria-label={open ? 'Close menu' : 'Open menu'} onClick={() => setOpen(!open)} className="grid size-11 cursor-pointer place-items-center rounded-md border-2 border-gs-outline min-[1000px]:hidden">
            {open ? <X aria-hidden className="size-5" /> : <Menu aria-hidden className="size-5" />}
          </button>
        </div>
      </nav>
      <div id="en-menu" hidden={!open} className="en-menu en-card en-card-lift mt-3 p-2 min-[1000px]:hidden">
        <ul className="grid">{items('en-nav-link !min-h-13 !text-[19px]')}</ul>
      </div>
    </header>
  );
}
