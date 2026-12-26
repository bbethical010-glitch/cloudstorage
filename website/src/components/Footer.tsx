import { LEGAL, SITE } from '../config';
import { link } from '../lib/paths';
import { SkyCanvas } from '../sky/SkyCanvas';
import { SKIES, skyVars } from '../sky/skies';
import { NAV } from './Nav';
import { Socials } from './Socials';

/** Every page ends at night. The stars join up under the pointer; a tap sends one falling. */
export function Footer() {
  return (
    <footer className="en-sky en-frame border-t-2 border-gs-outline pt-20 max-sm:!pt-14" data-sky="" style={skyVars(SKIES.off)}>
      <SkyCanvas scene="off" sky={SKIES.off} />
      <div className="en-container en-cols !gap-y-10">
        <div>
          <p className="en-poster text-[clamp(2rem,3.4vw,3.2rem)]">{SITE.tagline}</p>
          <Socials className="mt-6" />
        </div>
        <div className="en-foot-links"><nav aria-label="Pages"><ul className="grid gap-1 text-[17px]">{[...NAV, { label: 'The founder', href: link('/founder/') }].map((l) => <li key={l.label}><a href={l.href} className="en-link inline-flex min-h-11 min-[960px]:min-h-9 items-center no-underline hover:underline">{l.label}</a></li>)}</ul></nav>
        <nav aria-label="Legal"><ul className="grid gap-1 text-[17px]">{LEGAL.links.map((l) => <li key={l.href}><a href={l.href} className="en-link inline-flex min-h-11 min-[960px]:min-h-9 items-center no-underline hover:underline">{l.label}</a></li>)}</ul></nav></div>
      </div>
      <p className="en-container mt-14 max-sm:!mt-10 text-[14.5px] font-medium opacity-80">© {SITE.year} Enablit. Google Play is a trademark of Google LLC. Mac is a trademark of Apple Inc. Windows is a trademark of Microsoft.</p>
      <p aria-hidden className="en-giant pb-[1.5vw]">Enablit</p>
      <a href={link('/')} className="en-link sr-only focus:not-sr-only focus:!my-6 focus:!inline-block">Back to the start page</a>
    </footer>
  );
}
