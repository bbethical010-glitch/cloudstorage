import { Plus } from 'lucide-react';
import type { ReactNode } from 'react';
import { CONTACT } from '../config';
import { link } from '../lib/paths';
import { WeatherBoard } from '../sky/WeatherBoard';
import { PageSky } from './PageSky';

const HELP: { title: string; items: [string, string, ReactNode][] }[] = [
  { title: 'Opening your drive', items: [
    ['link', 'My link doesn’t open', <ol><li>Look at the phone or computer with the drive. It should say <strong>Your cloud is on</strong>. If it says it’s resting, tap the weather.</li><li>Check that it has internet.</li><li>After a quiet spell the first visit can take up to a minute. Wait, then load the page again.</li></ol>],
    ['invite', 'An invite opens in the browser, not in the app', <p>On the phone, open Android Settings, then Apps, Enablit, <strong>Open by default</strong>, and turn on “Open supported links”. You can also scan the code, or paste it into the app.</p>],
  ] },
  { title: 'On a phone', items: [
    ['usb', 'My drive doesn’t show up', <p>Plug it in and wait until Android says it’s connected. On Home, choose <strong>Change</strong> next to Your folder and pick a folder on the drive.</p>],
    ['awake', 'My cloud keeps turning off', <ul><li>Allow notifications for Enablit. The small notice keeps it running.</li><li>In Android Settings, set the battery use of Enablit to <strong>Unrestricted</strong>.</li><li>Xiaomi, vivo, OPPO, realme and some others also need <strong>auto-launch</strong>. The app shows a shortcut if your phone has it.</li></ul>],
  ] },
  { title: 'On a computer', items: [
    ['computer', 'My computer won’t open Enablit', <p>Follow the steps on the <a href={link('/download/#install')}>download page</a>. Apple and Microsoft don’t know the test version yet, so your computer asks if you trust it.</p>],
    ['sleep', 'It goes offline when the computer sleeps', <p>In Enablit, open More and turn on the switch that keeps the computer awake. Closing a laptop’s lid still puts it to sleep.</p>],
    ['drive', 'The drive isn’t in the list', <p>Check that Finder or File Explorer can open it. Then choose <strong>Change</strong> next to the drive.</p>],
  ] },
];

export function SupportPage() {
  return (<>
    <PageSky weather="offline" title="Let’s clear this up" lede="Something not working? Most of the time it’s the plug, the internet, or a phone that fell asleep." hint="Wipe the fog away" />
    <section className="en-frame en-section"><div className="en-container">
      <h2 className="en-poster en-poster-lg max-w-[12em]">What does your app show?</h2>
      <p className="en-lede mt-5 mb-10 max-w-[34em] text-gs-text-2">Look at the weather on the Home screen, then press the same picture here.</p>
      <WeatherBoard first="nofolder" />
    </div></section>
    <section className="en-frame pb-28 max-sm:!pb-20"><div className="en-container grid gap-14">
      {HELP.map((group) => <div key={group.title} className="en-cols !gap-y-5"><h2 className="en-poster text-[clamp(1.9rem,3vw,2.9rem)]">{group.title}</h2>
        <div className="en-card en-wide divide-y-2 divide-gs-outline overflow-hidden">{group.items.map(([id, q, a]) => <details key={id} id={id} className="en-faq scroll-mt-28"><summary>{q}<Plus aria-hidden className="size-6" /></summary><div className="en-prose px-5 pb-5">{a}</div></details>)}</div></div>)}
      <div id="contact" className="en-card en-card-lift scroll-mt-28 en-tint p-7 sm:p-10" style={{ '--tint': 'var(--gs-tint-mustard)' } as React.CSSProperties}>
        <h2 className="en-poster text-[clamp(1.9rem,3vw,2.9rem)]">Still stuck?</h2>
        <p className="en-lede mt-3 max-w-[36em]">Tell us what you tried and what you saw. In the app, <strong>Report this problem</strong> is right under every error. Or write to <a className="underline underline-offset-4" href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a>. Please never send your password.</p>
        <p className="mt-6"><a href={link('/report/')} className="en-btn en-btn-red">Write to us</a></p>
      </div>
      <div id="security" className="max-w-[44em] scroll-mt-28"><h2 className="en-h3">Found a security problem?</h2><p className="mt-2 text-[17px] leading-relaxed text-gs-text-2">Email <a className="underline underline-offset-4" href={`mailto:${CONTACT.email}`}>{CONTACT.email}</a> with “Security” in the subject and the steps to see it happen. We’ll answer within 48 hours. Please give us a fair chance to fix it before you tell others.</p></div>
    </div></section>
  </>);
}
