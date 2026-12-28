import type { ReactNode } from 'react';
import { OnThisPage } from '../components/OnThisPage';
import { CONTACT, LEGAL } from '../config';
import { PageSky } from '../pages/PageSky';
import type { Scene } from '../sky/SkyCanvas';
import type { Sky, Weather } from '../sky/skies';

export type Section = { id: string; title: string; body: ReactNode };

/** The sky is only the header. Below it, plain reading: nothing moves, and the whole text is there without JavaScript. */
export function LegalLayout({ weather, scene, sky, hint, title, intro, sections, updated = LEGAL.updated }: {
  weather: Weather; scene?: Scene; sky?: Sky; hint?: string; title: string; intro: ReactNode; sections: Section[]; updated?: string;
}) {
  return (<>
    <PageSky weather={weather} scene={scene} sky={sky} hint={hint} short calm title={title} />
    <div className="en-frame py-12 sm:py-20"><div className="en-container en-cols">
      <nav aria-label="On this page" className="hidden h-full min-[960px]:block"><ol className="sticky top-[calc(var(--en-nav)+28px)] grid gap-0.5 text-[15px]">{sections.map((s) => <li key={s.id}><a href={`#${s.id}`} className="-mx-2.5 block rounded-md px-2.5 py-1.5 font-medium text-gs-text-2 hover:bg-gs-tint-mustard hover:text-gs-text">{s.title}</a></li>)}</ol></nav>
      <div className="en-wide max-w-3xl">
        {CONTACT.placeholder && <p className="mb-8 rounded-md border-2 border-gs-warning bg-gs-warning-bg px-4 py-3 text-[15px] font-medium text-gs-warning">Draft for review: the contact address, the publisher’s name and the governing law on this page are placeholders until the site goes live.</p>}
        <div className="en-lede font-medium">{intro}</div>
        <p className="mt-3 mb-12 max-[959px]:!mb-6 text-[15px] font-medium text-gs-text-2">Last updated {updated}</p>
        <OnThisPage parts={sections} />
        <article className="en-prose">{sections.map((s) => <section key={s.id} aria-labelledby={s.id}><h2 id={s.id}>{s.title}</h2>{s.body}</section>)}</article>
      </div>
    </div></div>
  </>);
}

export const Mail = () => <a href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a>;
