import { Check, Copy, Download, HardDrive } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { AppleIcon, WindowsIcon } from '../components/StoreIcons';
import { link } from '../lib/paths';
import { DOWNLOADS, RELEASES, type Release } from '../releases';

const megabytes = (bytes: number) => `${Math.round(bytes / 1e6)} MB`;

const SYSTEMS = {
  macos: { id: 'mac', name: 'Mac', Icon: AppleIcon, needs: 'Macs with an Apple chip (M1 or newer), macOS 11 or newer', note: <>Not sure? Open the Apple menu, then <strong>About This Mac</strong>. Next to “Chip” it says Apple. Macs with an Intel processor can’t use it yet.</> },
  windows: { id: 'windows', name: 'Windows', Icon: WindowsIcon, needs: 'Windows 10 or 11, 64-bit', note: <>That is almost every Windows computer. Computers with an ARM processor, like some Surface models, can’t use it yet.</> },
} as const;

function Offer({ system }: { system: keyof typeof SYSTEMS }) {
  const { id, name, Icon, needs, note } = SYSTEMS[system];
  const release: Release | null = RELEASES[system];
  return (
    <section id={id} aria-labelledby={`${id}-title`} className="en-card flex h-full scroll-mt-28 flex-col p-7">
      <div className="flex items-start justify-between gap-3">
        <span className="grid size-12 place-items-center rounded-lg bg-gs-surface-2"><Icon className="size-6" /></span>
        <span className={`rounded-full px-2.5 py-1 font-mono text-[11px] font-medium ${release ? 'bg-gs-success-bg text-gs-success' : 'bg-gs-warning-bg text-gs-warning'}`}>{release ? 'Beta' : 'Coming soon'}</span>
      </div>
      <h2 id={`${id}-title`} className="mt-6 text-[26px] font-bold tracking-[-0.02em]">Enablit for {name}</h2>
      <p className="mt-1 text-[15px] font-medium">{needs}</p>
      <p className="mt-2 mb-7 text-[14.5px] leading-relaxed text-gs-text-2">{note}</p>
      {release ? (
        <div className="mt-auto">
          <a href={`${DOWNLOADS}/${release.file}`} className="flex h-13 items-center justify-center gap-2 rounded-lg bg-gs-text px-6 text-[16.5px] font-semibold text-gs-bg"><Download aria-hidden className="size-5" />Download for {name}</a>
          <p className="mt-3 text-center text-[13.5px] text-gs-text-2">Version {release.version} · {megabytes(release.bytes)} · {release.date}</p>
        </div>
      ) : <p className="mt-auto flex h-13 items-center justify-center rounded-lg border border-gs-border text-[16px] font-semibold text-gs-text-3">Not out yet</p>}
    </section>
  );
}

function Steps({ title, children }: { title: string; children: ReactNode }) {
  return <section className="en-prose"><h2>{title}</h2>{children}</section>;
}

/** What the computer says about the file, next to what it should say. Only for those who want to. */
function Checksum({ system, command }: { system: keyof typeof SYSTEMS; command: (file: string) => string }) {
  const release = RELEASES[system];
  const [copied, setCopied] = useState('');
  if (!release) return null;
  const copy = async (text: string) => { try { await navigator.clipboard.writeText(text); setCopied(text); } catch { setCopied(''); } };
  const line = (label: string, text: string) => (
    <div className="mt-3">
      <p className="text-[13px] font-medium">{label}</p>
      <div className="mt-1 flex items-start gap-2 rounded-md border border-gs-border bg-gs-surface-2 p-2.5">
        <span className="flex-1 font-mono text-[12px] leading-relaxed break-all">{text}</span>
        <button type="button" onClick={() => void copy(text)} aria-label={`Copy: ${label}`} className="grid size-8 shrink-0 cursor-pointer place-items-center rounded border border-gs-border-strong">{copied === text ? <Check aria-hidden className="size-4" /> : <Copy aria-hidden className="size-4" />}</button>
      </div>
    </div>
  );
  return (
    <div className="mt-8">
      <h3 className="text-[17px] font-semibold">{SYSTEMS[system].name}</h3>
      {line(system === 'macos' ? 'Paste this into Terminal and press Return' : 'Paste this into PowerShell and press Enter', command(release.file))}
      {line('It should show exactly this', system === 'macos' ? release.sha256 : release.sha256.toUpperCase())}
    </div>
  );
}

export function DownloadPage() {
  const { macos, windows } = RELEASES;
  return (
    <div className="en-frame pt-[calc(var(--en-nav)+56px)] pb-24">
      <div className="en-inset"><div className="en-container">
        <header className="max-w-3xl">
          <p className="en-eyebrow">For your computer</p>
          <h1 className="mt-4 text-[clamp(2.2rem,1.4rem+3vw,3.6rem)] leading-none font-bold tracking-[-0.045em]">Your computer puts the drive online.</h1>
          <p className="mt-6 text-[17px] leading-relaxed text-gs-text-2">Plug a pen drive, SSD, hard drive or SD card into your Mac or PC, and open it from anywhere. This is a first test version, so keep a copy of anything you can’t afford to lose.</p>
        </header>
        <div className="mt-12 grid gap-4 md:grid-cols-2"><Offer system="macos" /><Offer system="windows" /></div>
        <p className="mt-4 flex items-start gap-3 text-[14.5px] text-gs-text-2"><HardDrive aria-hidden className="mt-0.5 size-5 shrink-0" /><span>Want a phone to do it instead? <a className="underline underline-offset-4" href={link('/#download')}>Get Enablit for Android</a>. To only open a drive that is online already, you need no app: any browser does it.</span></p>

        {(macos || windows) && <div className="mt-6 max-w-3xl">
          {macos && <Steps title="Install it on your Mac">
            <ol>
              <li>Open the file you downloaded and drag <strong>Enablit</strong> onto the <strong>Applications</strong> folder next to it.</li>
              <li>Open Enablit from Applications. Your Mac says “Enablit” Not Opened, because Apple hasn’t checked it. Choose <strong>Done</strong>, not “Move to Trash”.</li>
              <li>Open <strong>System Settings</strong>, then <strong>Privacy &amp; Security</strong>. Scroll down to the message about Enablit and choose <strong>Open Anyway</strong>. Your Mac warns you once more: choose <strong>Open Anyway</strong> again, and use your password or fingerprint.</li>
              <li>When you choose your drive, your Mac asks if Enablit may use it. Choose <strong>Allow</strong>.</li>
            </ol>
          </Steps>}
          {windows && <Steps title="Install it on Windows">
            <ol>
              <li>Open the file you downloaded. Windows may say “Windows protected your PC”.</li>
              <li>Choose <strong>More info</strong>, then <strong>Run anyway</strong>, and follow the steps. Windows asks if the app may make changes.</li>
              <li>Open <strong>Enablit</strong> from the Start menu.</li>
            </ol>
          </Steps>}
          <Steps title="Why your computer warns you">
            <p>Apple and Microsoft vouch for apps whose makers pay them for a certificate. This test version has none yet, so your computer asks if you trust it. It asks this for any such app, and has not found anything wrong. Only go on with a file from this page.</p>
          </Steps>
          <Steps title="Getting a newer version">
            <ol>
              <li>Enablit tells you when a new version is ready. Download it here.</li>
              <li><strong>Quit Enablit first.</strong> Closing its window isn’t enough: choose Quit from the small cloud {macos && windows ? 'in the menu bar (Mac) or next to the clock (Windows)' : macos ? 'in the menu bar' : 'next to the clock'}.</li>
              <li>Install the new one the same way{macos ? <>. On a Mac, choose <strong>Replace</strong></> : ''}. Your name, link, people and files stay as they are.</li>
              {macos && <li>Your Mac asks once more about opening it. Then it asks if Enablit may use its key in the Keychain: type your Mac’s password and choose <strong>Always Allow</strong>. Otherwise your cloud can’t turn on.</li>}
            </ol>
          </Steps>
          <Steps title="Removing Enablit">
            <p>In Enablit, open More, then Advanced, then <strong>Remove Enablit’s data</strong>. Then quit it and {macos && windows ? 'move it to the Trash (Mac), or uninstall it in Settings, Apps (Windows)' : macos ? 'move it to the Trash' : 'uninstall it in Settings, Apps'}. Your files stay on the drive.</p>
          </Steps>
          <section aria-labelledby="check" className="mt-14 border-t border-gs-border pt-10">
            <h2 id="check" className="text-[22px] font-bold tracking-[-0.02em]">Check your download (if you like)</h2>
            <p className="mt-2 text-[15.5px] leading-relaxed text-gs-text-2">Every file has a fingerprint, called SHA-256. If yours is the same as here, you have exactly the file we made. If not, delete it and download it again.</p>
            <Checksum system="macos" command={(file) => `shasum -a 256 ~/Downloads/${file}`} />
            <Checksum system="windows" command={(file) => `(Get-FileHash "$HOME\\Downloads\\${file}").Hash`} />
          </section>
        </div>}
      </div></div>
    </div>
  );
}
