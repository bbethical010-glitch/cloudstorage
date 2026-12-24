import { Check, Copy } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { Devices } from '../components/Devices';
import { RELEASES } from '../releases';
import { PageSky } from './PageSky';

const NAMES = { macos: 'Mac', windows: 'Windows' };
const Steps = ({ title, children }: { title: string; children: ReactNode }) => <section className="en-prose"><h2>{title}</h2>{children}</section>;

/** What the computer says about the file, next to what it should say. Only for those who want to. */
function Checksum({ system, command }: { system: 'macos' | 'windows'; command: (file: string) => string }) {
  const release = RELEASES[system];
  const [copied, setCopied] = useState('');
  if (!release) return null;
  const copy = async (text: string) => { try { await navigator.clipboard.writeText(text); setCopied(text); } catch { setCopied(''); } };
  const line = (label: string, text: string) => (
    <div className="mt-3">
      <p className="text-[13px] font-medium">{label}</p>
      <div className="mt-1 flex items-start gap-2 rounded-md border-2 border-gs-outline bg-gs-surface-2 p-2.5">
        <span className="flex-1 font-mono text-[12px] leading-relaxed break-all">{text}</span>
        <button type="button" onClick={() => void copy(text)} aria-label={`Copy: ${label}`} className="grid size-8 shrink-0 cursor-pointer place-items-center rounded border-2 border-gs-outline">{copied === text ? <Check aria-hidden className="size-4" /> : <Copy aria-hidden className="size-4" />}</button>
      </div>
    </div>
  );
  return (
    <div className="mt-8">
      <h3 className="text-[17px] font-semibold">{NAMES[system]}</h3>
      {line(system === 'macos' ? 'Paste this into Terminal and press Return' : 'Paste this into PowerShell and press Enter', command(release.file))}
      {line('It should show exactly this', system === 'macos' ? release.sha256 : release.sha256.toUpperCase())}
    </div>
  );
}

/** Enablit for Mac and Windows opens this page when there is a new version, so its address never moves. */
export function DownloadPage() {
  const { macos, windows } = RELEASES; const [caught, setCaught] = useState(0);
  return (<>
    <PageSky weather="busy" scene="files" title="Get Enablit" lede="You need it on one phone or computer: the one your drive plugs into. Everywhere else, a browser is enough." hint={caught ? `${caught} caught` : 'Move the drive and catch some files'} onCatch={() => setCaught((n) => n + 1)} symbol={false}>
      <p className="mt-7 flex flex-wrap gap-3"><a href="#get" className="en-btn en-btn-sun">Choose your version</a></p><div className="h-28" />
    </PageSky>
    <section id="get" className="en-frame en-section"><div className="en-container"><h2 className="en-poster en-poster-lg mb-10">Where does your drive plug in?</h2><Devices /></div></section>
    <section id="install" className="en-frame pb-28"><div className="en-container">
      <h2 className="en-poster en-poster-lg mb-10">Step by step</h2>
        {(macos || windows) && <div className="max-w-3xl">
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
          <section aria-labelledby="check" className="mt-14 border-t-2 border-gs-outline pt-10">
            <h2 id="check" className="text-[22px] font-bold tracking-[-0.02em]">Check your download (if you like)</h2>
            <p className="mt-2 text-[15.5px] leading-relaxed text-gs-text-2">Every file has a fingerprint, called SHA-256. If yours is the same as here, you have exactly the file we made. If not, delete it and download it again.</p>
            <Checksum system="macos" command={(file) => `shasum -a 256 ~/Downloads/${file}`} />
            <Checksum system="windows" command={(file) => `(Get-FileHash "$HOME\\Downloads\\${file}").Hash`} />
          </section>
        </div>}
    </div></section>
  </>);
}
