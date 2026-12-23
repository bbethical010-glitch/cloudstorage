import { AnimatePresence, m, useScroll, useTransform } from 'motion/react';
import {
  BatteryCharging, Bell, Cable, Check, ChevronDown, Download, FolderLock, FolderOpen, Globe, HardDrive, HardDriveDownload, History,
  KeyRound, Laptop, Link2, LockKeyhole, QrCode, Search, ShieldCheck, Smartphone, Star, Trash2, Usb, UserPlus, Zap,
} from 'lucide-react';
import { useEffect, useRef, useState, type ReactNode } from 'react';
import { CtaButton } from '../components/CtaButton';
import { Reveal } from '../components/Reveal';
import { AppleIcon, PlayIcon, WindowsIcon } from '../components/StoreIcons';
import { WeatherElement } from '../components/Weather';
import { Wordmark } from '../components/Wordmark';
import { APP, STORES, type StoreStatus } from '../config';
import { EASE_OUT } from '../lib/hooks';
import { link } from '../lib/paths';
import { RELEASES } from '../releases';

function SectionHead({ eyebrow, title, lede, center = false }: { eyebrow: string; title: ReactNode; lede?: ReactNode; center?: boolean }) {
  return (
    <Reveal className={center ? 'mx-auto max-w-2xl text-center' : 'max-w-2xl'}>
      <p className="en-eyebrow">{eyebrow}</p>
      <h2 className="en-h2 mt-4">{title}</h2>
      {lede && <p className="mt-5 text-[17px] leading-relaxed text-gs-text-2">{lede}</p>}
    </Reveal>
  );
}

const Wrap = ({ children, className = '' }: { children: ReactNode; className?: string }) => (
  <div className={`en-frame ${className}`}><div className="en-inset"><div className="en-container">{children}</div></div></div>
);

/* ---------- How it works: the app's own three ideas ---------- */

const HOW = [
  { Icon: HardDrive, title: 'Plug in your drive', text: 'An SSD, hard drive, pen drive or SD card, into a spare Android phone. A USB-C (OTG) adapter is all it takes.', weather: 'off' as const },
  { Icon: Smartphone, title: 'Turn on your cloud', text: 'Enablit puts the drive online behind your own name and password. Your files stay on the drive.', weather: 'on' as const },
  { Icon: Laptop, title: 'Open it anywhere', text: "From your laptop, at work or on a friend's computer: open, upload and share in any browser.", weather: 'busy' as const },
];

export function HowItWorks() {
  const ref = useRef<HTMLDivElement>(null);
  const { scrollYProgress } = useScroll({ target: ref, offset: ['start 80%', 'end 60%'] });
  const line = useTransform(scrollYProgress, [0, 1], ['0%', '100%']);
  return (
    <section id="how" className="en-section" aria-labelledby="how-title">
      <Wrap>
        <SectionHead eyebrow="How it works" title={<span id="how-title">Your drive, on the internet. In three steps.</span>}
          lede="A spare phone on a charger becomes the server for the drive plugged into it. Anything with a browser becomes a way in." />
        <div ref={ref} className="relative mt-16 grid gap-6 md:grid-cols-3">
          <span aria-hidden className="absolute top-[52px] right-[16%] left-[16%] hidden h-px bg-gs-border md:block">
            <m.span style={{ width: line }} className="block h-full bg-gs-primary" />
          </span>
          {HOW.map(({ Icon, title, text, weather }, i) => (
            <Reveal key={title} delay={i * 0.12} className="relative">
              <div className="en-card h-full p-6">
                <div className="flex items-center justify-between">
                  <span className="relative z-10 grid size-14 place-items-center rounded-lg border border-gs-border bg-gs-bg">
                    <Icon aria-hidden className="size-6" />
                  </span>
                  <WeatherElement state={weather} size={56} decorative />
                </div>
                <p className="en-step-num mt-6">0{i + 1}</p>
                <h3 className="mt-1 text-[20px] font-semibold tracking-[-0.02em]">{title}</h3>
                <p className="mt-2 text-[15px] leading-relaxed text-gs-text-2">{text}</p>
              </div>
            </Reveal>
          ))}
        </div>
      </Wrap>
    </section>
  );
}

/* ---------- Features: everything here ships in the app today ---------- */

const FEATURES = [
  { Icon: HardDrive, title: 'Any drive you can plug in', text: 'Portable SSDs, hard drives, pen drives and SD cards: if Android can open it, Enablit can put it online. Or use the phone\u2019s own storage.', big: true },
  { Icon: Globe, title: 'Any browser, anywhere', text: 'Windows, Mac, Linux, a tablet or a friend\u2019s laptop. Nothing to install on the other side, no port forwarding.', big: true },
  { Icon: UserPlus, title: 'Invite people', text: 'Look and download, add files, or everything. Each person gets their own sign-in.' },
  { Icon: Link2, title: 'Share links', text: 'Send a link to one file or folder that works without a sign-in, and stop it any time.' },
  { Icon: Trash2, title: 'The Bin', text: 'Deleted files wait 30 days before they go, so a slip is never final.' },
  { Icon: FolderLock, title: 'Vault', text: 'Encrypted in your browser before it leaves, with a passphrase only you know.' },
  { Icon: ShieldCheck, title: 'Checked when it lands', text: 'Uploads are checked on arrival. Enablit never says "done" until the drive has it.' },
  { Icon: Search, title: 'Recent, Favorites and search', text: 'Find what you opened yesterday, star what you need often, search the whole drive.' },
  { Icon: Cable, title: 'Knows when a drive is unplugged', text: 'If the drive comes out, Enablit says so plainly and picks up again when it\u2019s back.' },
  { Icon: QrCode, title: 'Phone to phone', text: 'Scan another phone\u2019s code and open its drive from yours, right in the Enablit app.', wide: true },
];

export function Features() {
  return (
    <section id="features" className="en-section en-grid-bg border-y border-gs-border" aria-labelledby="features-title">
      <Wrap>
        <SectionHead eyebrow="Features" title={<span id="features-title">A NAS, minus <span className="en-mark">the NAS</span>.</span>}
          lede="Everything you'd want from network storage, running on a drive and a phone you already own." />
        <ul className="mt-14 grid gap-4 sm:grid-cols-2 lg:grid-cols-4">
          {FEATURES.map(({ Icon, title, text, big, wide }, i) => (
            <Reveal as="li" key={title} delay={(i % 4) * 0.06} className={big || wide ? 'sm:col-span-2' : ''}>
              <div className="en-card group h-full p-6 transition-[transform,box-shadow] duration-300 hover:-translate-y-0.5 hover:shadow-[0_18px_40px_-26px_var(--en-shadow)]">
                <span className="grid size-10 place-items-center rounded-md bg-gs-primary-subtle text-gs-primary-text transition-transform duration-300 group-hover:rotate-[-6deg]">
                  <Icon aria-hidden className="size-5" />
                </span>
                <h3 className={`mt-5 font-semibold tracking-[-0.02em] ${big ? 'text-[22px]' : 'text-[17px]'}`}>{title}</h3>
                <p className="mt-2 text-[14.5px] leading-relaxed text-gs-text-2">{text}</p>
              </div>
            </Reveal>
          ))}
        </ul>
      </Wrap>
    </section>
  );
}

/* ---------- Get started: the app's real setup, step by step ---------- */

const STEPS = [
  { title: 'Get the app', text: `Install Enablit on a spare Android phone (${APP.minAndroid} or newer) that can live on a charger next to your drive.`, Icon: Download, screen: 'install' },
  { title: 'Plug in your drive', text: 'Connect the SSD, hard drive or pen drive with a USB-C (OTG) adapter, or put in the SD card. Android shows a notice once it can read it.', Icon: Usb, screen: 'plug' },
  { title: 'Where should your files live?', text: 'Pick the drive, or a folder on it, in Android\u2019s picker. Enablit can only see the folder you pick.', Icon: FolderOpen, screen: 'folder' },
  { title: 'Choose a name and password', text: "You'll type these on your laptop to open your files. At least 8 characters. Forget it later? Set a new one on the phone.", Icon: KeyRound, screen: 'password' },
  { title: 'Help your phone keep Enablit awake', text: 'Phones pause apps to save battery. Allow notifications, set Battery to \u201cUnrestricted\u201d, and let it auto-launch if your phone asks.', Icon: BatteryCharging, screen: 'awake' },
  { title: 'Turn on your cloud', text: 'Tap the weather. The first time can take up to a minute while Enablit online wakes up.', Icon: Zap, screen: 'on' },
  { title: 'Open it on your laptop', text: 'Go to your link in any browser and sign in. Anything you add there goes straight to the drive.', Icon: Laptop, screen: 'laptop' },
] as const;

function StepScreen({ screen }: { screen: (typeof STEPS)[number]['screen'] }) {
  const row = (label: string, done = true) => (
    <li className="flex items-center gap-2.5 rounded-md border border-gs-border bg-gs-surface px-3 py-2.5 text-[13px]">
      <span className={`grid size-5 place-items-center rounded-full ${done ? 'bg-gs-success text-gs-bg' : 'border border-gs-border-strong'}`}>{done && <Check aria-hidden className="size-3" strokeWidth={3} />}</span>
      {label}
    </li>
  );
  switch (screen) {
    case 'install':
      return (
        <div className="flex flex-col items-center text-center">
          <Wordmark className="w-44" still />
          <p className="mt-5 text-[17px] font-semibold">Hi! Let's make your own cloud.</p>
          <p className="mt-1 text-[13px] text-gs-text-2">Your phone keeps your files. You open them from any browser, anywhere.</p>
          <span className="mt-5 rounded-md bg-gs-text px-4 py-2.5 text-[13px] font-semibold text-gs-bg">Got it, let's set up</span>
          <span className="mt-2 font-mono text-[11px] text-gs-text-3">Takes about 2 minutes</span>
        </div>
      );
    case 'plug':
      return (
        <div className="flex flex-col items-center text-center">
          <div className="flex items-center gap-3">
            <span className="grid size-16 place-items-center rounded-lg border border-gs-border bg-gs-surface"><Smartphone aria-hidden className="size-8" /></span>
            <span aria-hidden className="h-1 w-10 rounded-full bg-gs-text" />
            <span className="grid size-16 place-items-center rounded-lg border border-gs-text bg-gs-surface"><HardDrive aria-hidden className="size-8" /></span>
          </div>
          <p className="mt-5 text-[17px] font-semibold">USB drive connected</p>
          <p className="mt-1 text-[13px] text-gs-text-2">Portable SSD · exFAT · 1 TB</p>
          <ul className="mt-4 flex flex-wrap justify-center gap-1.5 text-[12px]">
            {['SSD', 'Hard drive', 'Pen drive', 'SD card'].map((d) => <li key={d} className="rounded-md border border-gs-border bg-gs-surface px-2 py-1">{d}</li>)}
          </ul>
        </div>
      );
    case 'folder':
      return (
        <div>
          <p className="text-[17px] font-semibold">Where should your files live?</p>
          <ul className="mt-4 grid gap-2">
            <li className="flex items-center gap-2.5 rounded-md border border-gs-text bg-gs-surface px-3 py-2.5 text-[13px] font-semibold"><HardDrive aria-hidden className="size-4 text-gs-folder-ink" />Portable SSD<span className="ml-auto font-mono text-[11px] font-normal text-gs-text-2">USB drive</span></li>
            <li className="flex items-center gap-2.5 rounded-md border border-gs-border bg-gs-surface px-3 py-2.5 text-[13px]"><FolderOpen aria-hidden className="size-4 text-gs-folder-ink" />Enablit<span className="ml-auto font-mono text-[11px] text-gs-text-2">Phone</span></li>
          </ul>
          <p className="mt-3 text-[12px] text-gs-text-2">Enablit can only see the folder you pick. Nothing else on your phone.</p>
        </div>
      );
    case 'password':
      return (
        <div>
          <p className="text-[17px] font-semibold">Choose a name and password</p>
          <div className="mt-4 grid gap-3">
            <span className="block"><span className="text-[12px] font-medium">Name</span><span className="mt-1 block rounded-md border border-gs-control-border bg-gs-surface px-3 py-2 text-[13px]">alex</span></span>
            <span className="block"><span className="text-[12px] font-medium">Password</span><span className="mt-1 block rounded-md border border-gs-control-border bg-gs-surface px-3 py-2 font-mono text-[13px] tracking-[0.3em]">••••••••••</span></span>
            <span className="text-[12px] text-gs-success">Good. At least 8 characters.</span>
          </div>
        </div>
      );
    case 'awake':
      return (
        <div>
          <p className="text-[17px] font-semibold">Help your phone keep Enablit awake</p>
          <ul className="mt-4 grid gap-2">
            {row('Notifications · allowed')}
            {row('Battery · unrestricted')}
            {row('Let it auto-launch', false)}
          </ul>
          <p className="mt-3 text-[12px] text-gs-text-2">These keep your cloud on when the screen is off.</p>
        </div>
      );
    case 'on':
      return (
        <div className="flex flex-col items-center text-center">
          <WeatherElement state="on" size={120} decorative />
          <p className="mt-2 text-[19px] font-semibold">Your cloud is on!</p>
          <p className="mt-1 text-[13px] text-gs-text-2">Last step: open it on your laptop.</p>
        </div>
      );
    default:
      return (
        <div>
          <span className="flex items-center gap-2 rounded-md border border-gs-border bg-gs-surface-2 px-3 py-2 font-mono text-[11.5px] text-gs-text-2"><LockKeyhole aria-hidden className="size-3.5" />…/console/#/n/7F3A…C91E</span>
          <p className="mt-5 text-[19px] font-semibold">Your laptop is in!</p>
          <p className="mt-1 text-[13px] text-gs-text-2">Anything you add there goes straight to your drive.</p>
          <ul className="mt-4 grid gap-2">
            {row('Send yourself a file')}
            {row('Share something', false)}
          </ul>
        </div>
      );
  }
}

export function GetStarted() {
  const [active, setActive] = useState(0);
  const items = useRef<(HTMLLIElement | null)[]>([]);

  // The step nearest the middle of the screen is the one shown in the phone.
  useEffect(() => {
    const io = new IntersectionObserver((entries) => {
      entries.forEach((e) => { if (e.isIntersecting) setActive(Number((e.target as HTMLElement).dataset.step)); });
    }, { rootMargin: '-45% 0px -45% 0px' });
    items.current.forEach((el) => el && io.observe(el));
    return () => io.disconnect();
  }, []);

  return (
    <section id="start" className="en-section" aria-labelledby="start-title">
      <Wrap>
        <SectionHead eyebrow="Get started" title={<span id="start-title">Online in about two minutes.</span>}
          lede="What you need: a spare Android phone that can stay on a charger, your drive, a USB-C (OTG) adapter if the drive needs one, and a password you'll remember." />
        <div className="mt-14 grid gap-10 lg:grid-cols-[1fr_380px] lg:gap-16">
          <ol className="grid gap-4">
            {STEPS.map(({ title, text, Icon }, i) => (
              <li key={title} data-step={i} ref={(el) => { items.current[i] = el; }}>
                <button
                  type="button"
                  onClick={() => setActive(i)}
                  aria-current={active === i ? 'step' : undefined}
                  className={`flex w-full cursor-pointer gap-4 rounded-lg border p-5 text-left transition-colors duration-300 ${active === i ? 'border-gs-text bg-gs-surface shadow-[0_18px_40px_-28px_var(--en-shadow)]' : 'border-gs-border bg-transparent hover:bg-gs-surface/60'}`}
                >
                  <span className={`grid size-11 shrink-0 place-items-center rounded-md transition-colors duration-300 ${active === i ? 'bg-gs-primary text-gs-on-primary' : 'bg-gs-surface-2 text-gs-text-2'}`}>
                    <Icon aria-hidden className="size-5" />
                  </span>
                  <span>
                    <span className="en-step-num">Step {i + 1} of {STEPS.length}</span>
                    <span className="mt-0.5 block text-[18px] font-semibold tracking-[-0.02em]">{title}</span>
                    <span className="mt-1 block text-[14.5px] leading-relaxed text-gs-text-2">{text}</span>
                  </span>
                </button>
                {/* On phones the step's screen opens right under it; wide screens show it in the side card. */}
                {active === i && (
                  <div className="mx-1 -mt-1 rounded-b-lg border border-t-0 border-gs-border bg-gs-bg p-5 lg:hidden"><StepScreen screen={STEPS[i].screen} /></div>
                )}
              </li>
            ))}
          </ol>
          <div className="hidden lg:sticky lg:top-[calc(var(--en-nav)+40px)] lg:block lg:self-start">
            <div className="en-card relative overflow-hidden p-2">
              <div className="flex items-center gap-1.5 px-3 pt-2 pb-3">
                {STEPS.map((_, i) => <span key={i} className={`h-1 flex-1 rounded-full transition-colors duration-500 ${i <= active ? 'bg-gs-primary' : 'bg-gs-surface-3'}`} />)}
              </div>
              <div className="relative min-h-[330px] rounded-md bg-gs-bg p-6">
                <AnimatePresence mode="wait" initial={false}>
                  <m.div key={active} initial={{ opacity: 0, transform: 'translateY(12px)' }} animate={{ opacity: 1, transform: 'translateY(0px)' }} exit={{ opacity: 0, transform: 'translateY(-10px)' }} transition={{ duration: 0.35, ease: EASE_OUT }}>
                    <StepScreen screen={STEPS[active].screen} />
                  </m.div>
                </AnimatePresence>
              </div>
            </div>
            <p className="mt-3 text-center font-mono text-[11.5px] text-gs-text-3">Screens from the Enablit app, simplified</p>
          </div>
        </div>
      </Wrap>
    </section>
  );
}

/* ---------- Privacy: exactly what the in-app "What Enablit shares" card says ---------- */

export function PrivacySection() {
  const stays = ['Your files and their names, on your drive', 'Your password (only a scrambled check of it)', 'Who you invited and what they can do', 'Your activity and share links'];
  const shares = ['Its phone code (a random address, not your number)', 'App version and Android version', 'Whether notifications are on', 'A push token, only while notifications are allowed', 'Phone maker and model, only if you turn that on'];
  return (
    <section id="privacy" className="en-section border-y border-white/10 bg-[#1B1E20] text-[#F0F0ED]" aria-labelledby="privacy-title">
      <Wrap>
        <div className="grid gap-12 lg:grid-cols-2 lg:gap-20">
          <Reveal>
            <p className="en-eyebrow !text-white/60">Privacy</p>
            <h2 id="privacy-title" className="en-h2 mt-4">Your files never come to us. <span className="text-[#E9BE4C]">Here's the little that does.</span></h2>
            <p className="mt-5 text-[17px] leading-relaxed opacity-75">
              Enablit has no account with us and no copy of anything on your drive. To keep your link working and tell you about updates,
              the phone checks in every few hours. This is the whole list, the same one the app shows under “What Enablit shares”.
            </p>
            <p className="mt-5 text-[15px] leading-relaxed opacity-75">
              Over the internet, files pass through Enablit's relay, which forwards them and never stores them. For files that
              need more, the Vault encrypts them in your browser first.
            </p>
            <a href={link("/privacy/")} className="mt-7 inline-flex items-center gap-2 text-[15px] font-semibold underline underline-offset-4">Read the privacy policy</a>
          </Reveal>
          <div className="grid gap-4">
            <Reveal className="rounded-lg border border-white/15 p-6">
              <p className="flex items-center gap-2 text-[15px] font-semibold"><HardDrive aria-hidden className="size-4" />Stays on your drive and phone</p>
              <ul className="mt-4 grid gap-2.5 text-[14.5px] opacity-80">
                {stays.map((s) => <li key={s} className="flex gap-2.5"><Check aria-hidden className="mt-1 size-4 shrink-0 text-[#4FBF7F]" />{s}</li>)}
              </ul>
            </Reveal>
            <Reveal delay={0.1} className="rounded-lg border border-white/15 p-6">
              <p className="flex items-center gap-2 text-[15px] font-semibold"><Bell aria-hidden className="size-4" />Sent every few hours, to keep things working</p>
              <ul className="mt-4 grid gap-2.5 text-[14.5px] opacity-80">
                {shares.map((s) => <li key={s} className="flex gap-2.5"><span aria-hidden className="mt-2 size-1.5 shrink-0 rounded-full bg-[#E9BE4C]" />{s}</li>)}
              </ul>
              <p className="mt-4 text-[13px] opacity-60">File names, contents and passwords are never sent.</p>
            </Reveal>
          </div>
        </div>
      </Wrap>
    </section>
  );
}

/* ---------- Download ---------- */

const COMPUTERS = RELEASES.macos || RELEASES.windows;

function StoreCard({ Icon, name, detail, status, href, primary = false }: {
  Icon: (p: { className?: string }) => ReactNode; name: string; detail: string; status: StoreStatus; href: string; primary?: boolean;
}) {
  const live = status !== 'soon' && href;
  const body = (
    <>
      <div className="flex items-start justify-between gap-3">
        <span className={`grid size-12 place-items-center rounded-lg ${primary ? 'bg-gs-surface' : 'bg-gs-surface-2'}`}><Icon className="size-6" /></span>
        <span className={`rounded-full px-2.5 py-1 font-mono text-[11px] font-medium ${live ? 'bg-gs-success-bg text-gs-success' : 'bg-gs-warning-bg text-gs-warning'}`}>{!live ? 'Coming soon' : status === 'beta' ? 'Beta' : 'Available'}</span>
      </div>
      <h3 className="mt-6 text-[22px] font-semibold tracking-[-0.02em]">{name}</h3>
      <p className="mt-1 text-[14.5px] text-gs-text-2">{detail}</p>
      <span className={`mt-6 inline-flex items-center gap-2 text-[14.5px] font-semibold ${live ? '' : 'text-gs-text-3'}`}>
        {live ? <><HardDriveDownload aria-hidden className="size-4" />Download</> : 'Not out yet'}
      </span>
    </>
  );
  const cls = `en-card flex h-full flex-col p-6 ${primary ? 'border-gs-text' : ''}`;
  return live
    ? <a href={href} className={`${cls} transition-transform duration-300 hover:-translate-y-0.5`}>{body}</a>
    : <div className={cls} aria-disabled="true">{body}</div>;
}

export function DownloadSection() {
  return (
    <section id="download" className="en-section" aria-labelledby="download-title">
      <Wrap>
        <SectionHead center eyebrow="Download" title={<span id="download-title">Get Enablit.</span>}
          lede={`${COMPUTERS ? 'Install it where your drive is plugged in: an Android phone, or your own computer.' : 'The app runs on the Android phone your drive plugs into. Desktop apps for Windows and Mac are on the way; until then, any browser opens your drive.'}`} />
        <div className="mt-14 grid gap-4 md:grid-cols-3">
          <Reveal><StoreCard Icon={(p) => <PlayIcon {...p} />} name="Android" detail={`Google Play · ${APP.minAndroid} and up · version ${APP.version}`} status={STORES.googlePlay.status} href={STORES.googlePlay.href} primary /></Reveal>
          <Reveal delay={0.08}><StoreCard Icon={(p) => <WindowsIcon {...p} />} name="Windows" detail="Windows 10 and 11, 64-bit" status={RELEASES.windows ? 'beta' : 'soon'} href={link('/download/#windows')} /></Reveal>
          <Reveal delay={0.16}><StoreCard Icon={(p) => <AppleIcon {...p} />} name="Mac" detail="Apple chip, M1 or newer" status={RELEASES.macos ? 'beta' : 'soon'} href={link('/download/#mac')} /></Reveal>
        </div>
        <Reveal delay={0.1} className="mt-4">
          <div className="en-card flex flex-col items-start gap-4 p-6 sm:flex-row sm:items-center">
            <span className="grid size-12 shrink-0 place-items-center rounded-lg bg-gs-info-bg text-gs-info"><Globe aria-hidden className="size-6" /></span>
            <div className="flex-1">
              <p className="text-[17px] font-semibold">Already works on every computer</p>
              <p className="mt-0.5 text-[14.5px] text-gs-text-2">Open your link in Chrome, Edge, Safari or Firefox on Windows, Mac, Linux, iPhone or iPad. Nothing to install.</p>
            </div>
          </div>
        </Reveal>
      </Wrap>
    </section>
  );
}

/* ---------- About ---------- */

export function About() {
  const values = [
    { Icon: HardDrive, title: 'Your drives, still yours', text: 'Files stay on the drive you plugged in. Enablit only opens a way to it; there is nothing of yours for us to keep.' },
    { Icon: Star, title: 'Plain words', text: 'No jargon, no ALL CAPS warnings. If a drive is unplugged or something needs you, Enablit says what happened and what to do.' },
    { Icon: History, title: 'Honest status', text: 'The weather on your phone shows what is really happening: on, moving files, reconnecting, drive missing or resting.' },
  ];
  return (
    <section id="about" className="en-section border-t border-gs-border" aria-labelledby="about-title">
      <Wrap>
        <div className="grid gap-12 lg:grid-cols-[1fr_1.1fr] lg:gap-20">
          <Reveal>
            <p className="en-eyebrow">About</p>
            <h2 id="about-title" className="en-h2 mt-4">Drives in drawers deserve better.</h2>
            <p className="mt-5 text-[17px] leading-relaxed text-gs-text-2">
              Most of us have terabytes on portable SSDs, old hard drives, pen drives and SD cards, and none of it is
              reachable when you need it. A NAS fixes that, but costs money, space and an afternoon of setup.
            </p>
            <p className="mt-4 text-[17px] leading-relaxed text-gs-text-2">
              A spare Android phone already has USB, an internet connection and a battery that rides out a power cut.
              Enablit turns it into the server for whatever drive you plug in: a private link, your own password, and a
              web app that feels like any cloud drive. No monthly plan, no storage tiers.
            </p>
          </Reveal>
          <ul className="grid gap-4">
            {values.map(({ Icon, title, text }, i) => (
              <Reveal as="li" key={title} delay={i * 0.1} className="en-card flex gap-4 p-5">
                <span className="grid size-11 shrink-0 place-items-center rounded-md bg-gs-secondary/25 text-gs-text"><Icon aria-hidden className="size-5" /></span>
                <span>
                  <span className="block text-[17px] font-semibold">{title}</span>
                  <span className="mt-1 block text-[14.5px] leading-relaxed text-gs-text-2">{text}</span>
                </span>
              </Reveal>
            ))}
          </ul>
        </div>
      </Wrap>
    </section>
  );
}

/* ---------- FAQ ---------- */

const FAQ = [
  { q: 'Which drives work?', a: "Anything Android can open: portable SSDs, hard drives, pen drives and SD cards, plus the phone's own storage. Most phones read drives formatted as exFAT or FAT32; some also read NTFS. If the phone's Files app can open the drive, Enablit can put it online." },
  { q: 'What do I need to connect a drive?', a: 'A USB-C (OTG) adapter or cable for USB drives, or the phone\u2019s SD card slot. Bigger hard drives can need more power than a phone gives; use a drive with its own power supply or a powered USB hub.' },
  { q: 'Is Enablit free?', a: 'Yes. No subscription, no ads and no in-app purchases. Your space is whatever your drive holds.' },
  { q: 'Does the phone have to stay on?', a: 'Yes. The phone is the server for your drive, so it needs to be on, online and plugged in with its cloud turned on. A spare phone on a charger next to the drive is ideal.' },
  { q: 'What if the drive gets unplugged?', a: "Your files stay safe on the drive. Enablit shows \u201cCan't find your folder\u201d and asks you to plug the drive back in; browsers can't open it until you do." },
  { q: 'Can I use it from an iPhone or a Mac?', a: 'Yes, through the browser. The app runs on the Android phone the drive is plugged into, and you open the drive from any device with a browser. ' + (COMPUTERS ? 'A Mac or Windows computer can also put a drive online itself, with the beta app.' : 'Desktop apps for Windows and Mac are coming.') },
  { q: 'How fast is it?', a: "It depends mostly on the phone's internet upload speed and the drive. After a quiet spell, the first connection can take up to a minute while Enablit's online service wakes up." },
  { q: 'Can other people see my files?', a: 'Only people you invite or send a share link to. Each invite has its own sign-in and its own permissions, and you can remove it at any time.' },
  { q: 'What happens if I forget my password?', a: "Set a new one on the phone with \u201cReset your password\u201d. We can't recover it for you, because we never have it." },
  { q: 'What does Enablit know about me?', a: 'Very little: the phone checks in every few hours with its phone code, app and Android version, and whether notifications are on. The privacy policy lists everything.' },
];

export function Faq() {
  const [open, setOpen] = useState<number | null>(0);
  return (
    <section id="faq" className="en-section" aria-labelledby="faq-title">
      <Wrap className="max-w-none">
        <div className="mx-auto max-w-3xl">
          <SectionHead center eyebrow="FAQ" title={<span id="faq-title">Questions, answered.</span>} />
          <ul className="mt-12 grid gap-3">
            {FAQ.map(({ q, a }, i) => {
              const isOpen = open === i;
              return (
                <Reveal as="li" key={q} delay={Math.min(i, 4) * 0.04} className="en-card overflow-hidden">
                  <h3>
                    <button type="button" aria-expanded={isOpen} aria-controls={`faq-${i}`} onClick={() => setOpen(isOpen ? null : i)}
                      className="flex w-full cursor-pointer items-center justify-between gap-4 px-5 py-4 text-left text-[16.5px] font-semibold">
                      {q}
                      <ChevronDown aria-hidden className={`size-5 shrink-0 text-gs-text-2 transition-transform duration-300 ${isOpen ? 'rotate-180' : ''}`} />
                    </button>
                  </h3>
                  <AnimatePresence initial={false}>
                    {isOpen && (
                      <m.div id={`faq-${i}`} initial={{ height: 0, opacity: 0 }} animate={{ height: 'auto', opacity: 1 }} exit={{ height: 0, opacity: 0 }} transition={{ duration: 0.3, ease: EASE_OUT }}>
                        <p className="px-5 pb-5 text-[15px] leading-relaxed text-gs-text-2">{a}</p>
                      </m.div>
                    )}
                  </AnimatePresence>
                </Reveal>
              );
            })}
          </ul>
        </div>
      </Wrap>
    </section>
  );
}

/* ---------- Closing call to action ---------- */

export function FinalCta() {
  return (
    <section className="en-frame pb-16" aria-label="Get Enablit">
      <div className="en-inset">
        <Reveal className="en-container">
          <div className="relative overflow-hidden rounded-[28px] border border-gs-border bg-gs-surface px-6 py-16 text-center sm:px-12 sm:py-20">
            <div aria-hidden className="en-grid-bg absolute inset-0 opacity-60 [mask-image:radial-gradient(closest-side,#000,transparent)]" />
            <div className="relative">
              <Wordmark className="mx-auto w-[min(360px,70vw)]" label="Enablit" still />
              <p className="mx-auto mt-8 max-w-xl text-[19px] leading-relaxed text-gs-text-2">Give the drive in your drawer a link, and the spare phone one more job. Online in about two minutes.</p>
              <div className="mt-8 flex flex-wrap items-center justify-center gap-3">
                <CtaButton href="#download" label="Get the app" hoverLabel={STORES.googlePlay.status === 'live' ? 'Open Google Play' : 'Coming soon to Play'} />
                <a href="#start" className="en-ghost">How to set it up</a>
              </div>
            </div>
          </div>
        </Reveal>
      </div>
    </section>
  );
}
