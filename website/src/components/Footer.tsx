import { CONTACT, LEGAL, SITE } from '../config';
import { LogoMark } from './Logo';
import { NAV_LINKS } from './Nav';
import { link } from '../lib/paths';

export function Footer() {
  return (
    <footer className="en-frame mt-auto pb-8">
      <div className="en-inset">
        <div className="en-container border-t border-gs-border pt-12">
          <div className="grid gap-10 md:grid-cols-[1.4fr_1fr_1fr]">
            <div>
              <a href={link("/")} className="inline-flex items-center gap-2.5" aria-label="Enablit home">
                <LogoMark className="size-8" />
                <span className="text-[20px] font-bold tracking-[-0.04em]">Enablit</span>
              </a>
              <p className="mt-3 max-w-sm text-[14.5px] leading-relaxed text-gs-text-2">{SITE.tagline} No subscription, no account with us, and your files never leave your phone.</p>
            </div>
            <nav aria-label="Site">
              <p className="en-eyebrow">Explore</p>
              <ul className="mt-3 grid gap-2 text-[14.5px]">
                {NAV_LINKS.map((l) => <li key={l.href}><a className="text-gs-text-2 hover:text-gs-text" href={l.href}>{l.label}</a></li>)}
              </ul>
            </nav>
            <nav aria-label="Legal">
              <p className="en-eyebrow">Legal &amp; help</p>
              <ul className="mt-3 grid gap-2 text-[14.5px]">
                {LEGAL.links.map((l) => <li key={l.href}><a className="text-gs-text-2 hover:text-gs-text" href={l.href}>{l.label}</a></li>)}
                <li><a className="text-gs-text-2 hover:text-gs-text" href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a></li>
              </ul>
            </nav>
          </div>
          <p className="mt-12 font-mono text-[12px] text-gs-text-3">© {SITE.year} Enablit. Made for people who'd rather keep their files.</p>
        </div>
      </div>
    </footer>
  );
}
