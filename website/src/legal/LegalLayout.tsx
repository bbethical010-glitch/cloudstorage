import type { ReactNode } from 'react';
import { CONTACT, LEGAL } from '../config';

export type Section = { id: string; title: string; body: ReactNode };

/** Plain, fast reading pages: no scroll animations, so they read in full with or without JavaScript. */
export function LegalLayout({ eyebrow, title, intro, sections, updated = LEGAL.updated }: {
  eyebrow: string; title: string; intro: ReactNode; sections: Section[]; updated?: string;
}) {
  return (
    <div className="en-frame pt-[calc(var(--en-nav)+56px)] pb-24">
      <div className="en-inset">
        <div className="en-container">
          <header className="max-w-3xl">
            <p className="en-eyebrow">{eyebrow}</p>
            <h1 className="mt-4 text-[clamp(2.2rem,1.4rem+3vw,3.6rem)] leading-none font-bold tracking-[-0.045em]">{title}</h1>
            <p className="mt-4 font-mono text-[12.5px] text-gs-text-2">Last updated {updated}</p>
            <div className="mt-6 text-[17px] leading-relaxed text-gs-text-2">{intro}</div>
            {CONTACT.placeholder && (
              <p className="mt-6 rounded-md border border-gs-warning bg-gs-warning-bg px-4 py-3 text-[14px] text-gs-warning">
                Draft for review: the contact address, the publisher's name and the governing law on this page are placeholders until the site goes live.
              </p>
            )}
          </header>
          <div className="mt-14 grid gap-12 lg:grid-cols-[240px_1fr]">
            <nav aria-label="On this page" className="hidden lg:block">
              <div className="sticky top-[calc(var(--en-nav)+32px)]">
                <p className="en-eyebrow">On this page</p>
                <ol className="mt-3 grid gap-1.5 text-[14px]">
                  {sections.map((s, i) => (
                    <li key={s.id}><a href={`#${s.id}`} className="block rounded py-0.5 text-gs-text-2 hover:text-gs-text">{i + 1}. {s.title}</a></li>
                  ))}
                </ol>
              </div>
            </nav>
            <article className="en-prose max-w-3xl">
              {sections.map((s, i) => (
                <section key={s.id} aria-labelledby={s.id}>
                  <h2 id={s.id}>{i + 1}. {s.title}</h2>
                  {s.body}
                </section>
              ))}
            </article>
          </div>
        </div>
      </div>
    </div>
  );
}

export const Mail = () => <a href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a>;
