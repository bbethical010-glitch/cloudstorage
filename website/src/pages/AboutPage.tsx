import { DriveArt } from '../home/Drives';
import { link } from '../lib/paths';
import { PageSky } from './PageSky';

const PROMISES: [string, string][] = [
  ['Plain words', 'If a sentence in the app needs explaining, the sentence is wrong and gets rewritten.'],
  ['Your files are none of our business', 'They stay on your drive. We don’t keep a copy.'],
  ['Every problem can be reported', 'Wherever the app shows an error, it also has a way to tell us about it.'],
];

/** What Enablit is. Who makes it has a page of its own: /founder/. */
export function AboutPage() {
  return (<>
    <PageSky weather="on" title="About Enablit" lede="Enablit is the easy way to put the drives you already own online, and open them from anywhere while it’s running." hint="Tap the weather" />
    <section className="en-frame en-section"><div className="en-container en-cols">
      <h2 className="en-poster en-poster-lg">Your drive goes where you go</h2>
      <div className="en-wide grid max-w-[36em] gap-5 text-[clamp(1.1rem,1rem+.5vw,1.35rem)] leading-relaxed">
        <p>Photos, films and old projects often live on a pen drive, an SSD, a hard drive or an SD card. They only open where the drive is plugged in.</p>
        <p>Other ways to reach them from far away are complicated. With Enablit you plug the drive into a phone or laptop you already have and turn it on, wherever you happen to be. You get your own link, and you and the people you let in can open the files from anywhere, for as long as the drive stays plugged in and Enablit is running.</p>
        <p>You choose who else can look and who can add files. When you want it offline, turn it off or unplug the drive.</p>
        <p className="mt-3 flex flex-wrap gap-3"><a href={link('/download/')} className="en-btn en-btn-red">Get Enablit</a><a href={link('/how-it-works/')} className="en-btn">See how it works</a></p>
      </div>
    </div></section>
    <section className="en-frame border-t-2 border-gs-outline bg-gs-surface-2 py-20"><div className="en-container">
      <ul className="en-cols !gap-y-10">{PROMISES.map(([t, d], i) => <li key={t}><div className="mb-4 w-32" aria-hidden><DriveArt kind={(['pen', 'hdd', 'sd'] as const)[i]} /></div><h2 className="en-h3">{t}</h2><p className="mt-2 text-[17px] leading-relaxed text-gs-text-2">{d}</p></li>)}</ul>
      <p className="mt-14"><a href={link('/founder/')} className="en-btn">Meet the founder</a></p>
    </div></section>
  </>);
}
