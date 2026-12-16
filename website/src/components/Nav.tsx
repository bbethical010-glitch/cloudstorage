import { AnimatePresence, m } from 'motion/react';
import { Menu, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';
import { EASE_OUT } from '../lib/hooks';
import { CtaButton } from './CtaButton';
import { LogoMark } from './Logo';
import { ThemeToggle } from './ThemeToggle';
import { link } from '../lib/paths';

const SECTIONS = [
  { label: 'How it works', id: 'how' },
  { label: 'Features', id: 'features' },
  { label: 'Get started', id: 'start' },
  { label: 'Privacy', id: 'privacy' },
  { label: 'Download', id: 'download' },
  { label: 'FAQ', id: 'faq' },
];
/** Section links on a home page ('/' or the '/stencil/' design preview). */
export const navLinks = (home = '/') => SECTIONS.map((s) => ({ label: s.label, href: link(`${home}#${s.id}`) }));
export const NAV_LINKS = navLinks();

/** Floating frosted bar: clear at rest, firmer once the page moves. Its height is written to --en-nav. */
export function Nav({ current, home = '/' }: { current?: string; home?: string }) {
  const links = navLinks(home);
  const [open, setOpen] = useState(false);
  const [scrolled, setScrolled] = useState(false);
  const [hovered, setHovered] = useState<number | null>(null);
  const headerRef = useRef<HTMLElement>(null);

  useEffect(() => {
    const header = headerRef.current;
    if (!header) return;
    const measure = () => document.documentElement.style.setProperty('--en-nav', `${header.getBoundingClientRect().height}px`);
    const onScroll = () => setScrolled(window.scrollY > 12);
    const observer = new ResizeObserver(measure);
    observer.observe(header);
    measure();
    onScroll();
    window.addEventListener('scroll', onScroll, { passive: true });
    return () => { observer.disconnect(); window.removeEventListener('scroll', onScroll); };
  }, []);

  useEffect(() => {
    if (!open) return;
    const desktop = window.matchMedia('(min-width: 1280px)');
    const onKey = (e: KeyboardEvent) => { if (e.key === 'Escape') setOpen(false); };
    const onResize = () => { if (desktop.matches) setOpen(false); };
    window.addEventListener('keydown', onKey);
    desktop.addEventListener('change', onResize);
    return () => { window.removeEventListener('keydown', onKey); desktop.removeEventListener('change', onResize); };
  }, [open]);

  return (
    <header ref={headerRef} data-scrolled={scrolled || open} className="en-nav en-frame">
      <a href="#main" className="en-skip">Skip to content</a>
      <div className="en-nav-shell">
        <nav aria-label="Main" className="en-nav-bar relative flex h-[60px] items-center gap-6 lg:h-[64px]">
          <a href={link("/")} className="flex items-center gap-2.5 rounded-md" aria-label="Enablit home">
            <LogoMark className="size-[30px]" />
            <span className="text-[20px] font-bold tracking-[-0.04em]">Enablit</span>
          </a>

          <ul onPointerLeave={() => setHovered(null)} className="absolute left-1/2 hidden -translate-x-1/2 items-center gap-0.5 xl:flex">
            {links.map((link, i) => (
              <li key={link.label} className="relative">
                {hovered === i && (
                  <m.span layoutId="en-nav-hover" aria-hidden transition={{ type: 'spring', stiffness: 420, damping: 36 }} className="en-nav-hover absolute inset-0 rounded-lg" />
                )}
                <a
                  href={link.href}
                  aria-current={current === link.label ? 'page' : undefined}
                  onPointerEnter={() => setHovered(i)}
                  onFocus={() => setHovered(i)}
                  onBlur={() => setHovered(null)}
                  className={`relative flex items-center gap-1.5 rounded-lg px-3 py-2 text-[14px] font-medium whitespace-nowrap transition-colors duration-200 ${hovered === i ? 'text-gs-text' : 'text-gs-text-2'}`}
                >
                  {link.label}
                </a>
              </li>
            ))}
          </ul>

          <div className="ml-auto flex items-center gap-1.5">
            <ThemeToggle />
            <CtaButton href={link(`${home}#download`)} label="Get the app" hoverLabel="See downloads" size="sm" className="hidden sm:inline-flex" />
            <button
              type="button"
              aria-expanded={open}
              aria-controls={open ? 'en-menu' : undefined}
              aria-label={open ? 'Close menu' : 'Open menu'}
              onClick={() => setOpen((v) => !v)}
              className="grid size-11 cursor-pointer place-items-center rounded-lg border border-gs-border text-gs-text xl:hidden"
            >
              {open ? <X aria-hidden className="size-5" /> : <Menu aria-hidden className="size-5" />}
            </button>
          </div>
        </nav>
      </div>

      <AnimatePresence>
        {open && (
          <m.div
            id="en-menu"
            initial={{ opacity: 0, transform: 'translateY(-8px)' }}
            animate={{ opacity: 1, transform: 'translateY(0px)' }}
            exit={{ opacity: 0, transform: 'translateY(-6px)' }}
            transition={{ duration: 0.24, ease: EASE_OUT }}
            className="en-menu absolute inset-x-3 top-[calc(100%_+_8px)] rounded-xl bg-gs-surface p-2 sm:inset-x-4 xl:hidden"
          >
            <ul className="grid">
              {links.map((link) => (
                <li key={link.label}>
                  <a href={link.href} onClick={() => setOpen(false)} className="flex min-h-12 items-center rounded-lg px-3 text-[17px] font-medium text-gs-text hover:bg-gs-surface-2">
                    {link.label}
                  </a>
                </li>
              ))}
            </ul>
            <div className="mt-2 border-t border-gs-border pt-2 sm:hidden">
              <a href={link(`${home}#download`)} onClick={() => setOpen(false)} className="flex h-12 items-center justify-center rounded-lg bg-gs-text text-[15px] font-semibold text-gs-bg">Get the app</a>
            </div>
          </m.div>
        )}
      </AnimatePresence>
    </header>
  );
}
