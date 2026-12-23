import { Check, Copy, Smartphone } from 'lucide-react';
import { useEffect, useState } from 'react';
import { CONTACT, SERVICES } from '../config';
import { LegalLayout, Mail } from './LegalLayout';
import { link } from '../lib/paths';

export function DeletionPage() {
  return (
    <LegalLayout
      eyebrow="Data deletion"
      title="Delete what's yours, any time."
      intro={<p>Enablit has no account with us, so there's no account to close. Your files and settings live on your phone or computer, and you delete them there. The little the app sends online deletes itself, or we delete it on request.</p>}
      sections={[
        { id: 'files', title: 'Deleting files', body: (
          <>
            <ul>
              <li><strong>From the app or a browser:</strong> delete a file or folder and it moves to the <strong>Bin</strong>, where it waits 30 days so a mistake can be undone (<strong>Put back</strong>).</li>
              <li><strong>To delete for good straight away:</strong> open the Bin and choose <strong>Erase</strong> on an item, or <strong>Empty Bin</strong> for everything in it.</li>
              <li><strong>Outside Enablit:</strong> files are ordinary files in the folder you chose, so you can also delete them with Android's Files app, or on a computer in Finder or File Explorer.</li>
            </ul>
          </>
        ) },
        { id: 'signins', title: 'Signing everyone out', body: <p>On the phone, open More, then <strong>Reset your password</strong>. This turns your cloud off, signs everyone out and cancels every invite; then you set a new name and password. Share links can be stopped one by one under Sharing.</p> },
        { id: 'everything', title: 'Deleting everything on the phone', body: <p>Uninstall Enablit. Android then deletes all of the app's own data: sign-ins, invites, share links, activity and the phone's identity key. Your files stay in the folder you chose until you delete them, because they're your files, not the app's.</p> },
        { id: 'computer', title: 'Deleting everything on a computer', body: <p>In Enablit for Mac or Windows, open More, then Advanced, then <strong>Remove Enablit's data</strong>. That forgets your name, password, link and the people you invited, and deletes the computer's record online if there is internet. Then quit Enablit and move it to the Trash (Mac) or uninstall it in Settings, Apps (Windows). Your files stay on the drive.</p> },
        { id: 'online', title: 'Deleting what is online', body: (
          <>
            <ul>
              <li>The check-in record of a phone or computer is deleted automatically 12 months after its last check-in, and its history after 90 days.</li>
              <li>On a computer: More, then Advanced, then <strong>What Enablit shares</strong>, then <strong>Delete and stop</strong>.</li>
              <li>The push token is removed when you turn notifications off.</li>
              <li>To have the record deleted now, email <Mail /> with your phone code (in the app: More, then Connect another phone, then Show my phone's code). We'll delete it within 30 days and confirm. If the app is still installed, it will create a new record at its next check-in, so uninstall first.</li>
            </ul>
          </>
        ) },
      ]}
    />
  );
}

export function SupportPage() {
  return (
    <LegalLayout
      eyebrow="Support"
      title="Help with Enablit."
      intro={<p>Most problems come down to the phone or computer being asleep or offline. Start here, and write to us if you're stuck.</p>}
      sections={[
        { id: 'link', title: "My link doesn't open", body: (
          <ul>
            <li>Check the phone: Home should say <strong>Your cloud is on</strong>. If it says it's resting, tap the weather.</li>
            <li>The phone needs internet. "Only on your Wi-Fi" or "Reconnecting" means it can't reach Enablit online yet.</li>
            <li>After a quiet spell, the first connection can take up to a minute while Enablit online ({SERVICES.relay}) wakes up. Wait and reload.</li>
          </ul>
        ) },
        { id: 'awake', title: 'The cloud keeps turning off', body: (
          <ul>
            <li>Allow notifications for Enablit; the ongoing notice keeps it running.</li>
            <li>In Android settings, set Enablit's Battery to <strong>Unrestricted</strong>.</li>
            <li>Some phones (Xiaomi, vivo, OPPO, realme and others) also need <strong>auto-launch</strong> allowed. The app shows a shortcut when your phone has this setting.</li>
          </ul>
        ) },
        { id: 'usb', title: "My USB drive doesn't show up", body: <p>Plug it in and wait for Android's notice that it's connected. Then on Home choose <strong>Change</strong> next to Your folder and pick a folder on the drive in the system picker.</p> },
        { id: 'computer', title: 'Enablit on a Mac or Windows computer', body: (
          <ul>
            <li><strong>Your computer won't open it:</strong> follow the steps on the <a href={link('/download/')}>download page</a>. The beta has no certificate from Apple or Microsoft yet, so the computer asks if you trust it.</li>
            <li><strong>The cloud goes offline when the computer sleeps:</strong> in Enablit, open More and turn on the switch that keeps the computer awake. Closing a laptop's lid still puts it to sleep.</li>
            <li><strong>The drive doesn't show up:</strong> check that Finder or File Explorer can open it, then choose Change next to the drive.</li>
            <li><strong>Updating:</strong> quit Enablit first, then install the new version.</li>
          </ul>
        ) },
        { id: 'invite', title: 'An invite opens in the browser instead of the app', body: <p>On the phone, open Android Settings, then Apps, Enablit, Open by default, and turn on "Open supported links". You can also scan the code or paste it into the app.</p> },
        { id: 'contact', title: 'Contact us', body: <p>Email <Mail /> with what you tried and what you saw. Include your app version (shown in More) and your phone model or computer. Please don't send your password; we'll never ask for it.</p> },
        { id: 'security', title: 'Reporting a security problem', body: <p>Email <Mail /> with "Security" in the subject and the steps to reproduce it. Please give us a reasonable time to fix it before sharing details publicly. We'll reply within 48 hours.</p> },
      ]}
    />
  );
}

/**
 * /join fallback for Android App Links: when the link opens in a browser instead of the app, show the phone code and
 * try the app's own link. Same rules as the old page: only a 64-hex code is accepted, uppercased; nothing is sent anywhere.
 */
export function JoinPage() {
  const [code, setCode] = useState('');
  const [copied, setCopied] = useState<'no' | 'yes' | 'failed'>('no');

  useEffect(() => {
    const raw = new URLSearchParams(window.location.search).get('code') || '';
    const valid = /^[A-Fa-f0-9]{64}$/.test(raw) ? raw.toUpperCase() : '';
    setCode(valid);
    if (valid) {
      const t = setTimeout(() => { window.location.href = `easystoragecloud://join?code=${encodeURIComponent(valid)}&v=1`; }, 350);
      return () => clearTimeout(t);
    }
  }, []);

  const appLink = code ? `easystoragecloud://join?code=${encodeURIComponent(code)}&v=1` : 'easystoragecloud://join';
  const copy = async () => {
    if (!code) return;
    try { await navigator.clipboard.writeText(code); setCopied('yes'); } catch { setCopied('failed'); }
  };

  return (
    <div className="en-frame grid min-h-[80dvh] place-items-center pt-[calc(var(--en-nav)+40px)] pb-16">
      <div className="en-card w-full max-w-lg p-8">
        <span className="grid size-12 place-items-center rounded-lg bg-gs-primary-subtle text-gs-primary-text"><Smartphone aria-hidden className="size-6" /></span>
        <h1 className="mt-6 text-[28px] leading-tight font-bold tracking-[-0.03em]">Open this in Enablit</h1>
        <p className="mt-2 text-[15.5px] leading-relaxed text-gs-text-2">This link opens another phone's cloud in the Enablit app. If the app didn't open by itself, use the button below, or copy the code and paste it in the app under More, Connect another phone.</p>
        <p className="mt-6 text-[13px] font-medium">Their phone's code</p>
        <p className="mt-1 rounded-md border border-gs-border bg-gs-surface-2 px-3 py-2.5 font-mono text-[12px] break-all">{code || 'No code in this link'}</p>
        <div className="mt-6 grid gap-2.5 sm:grid-cols-2">
          <a href={appLink} className="flex h-12 items-center justify-center rounded-lg bg-gs-text font-semibold text-gs-bg">Open in the app</a>
          <button type="button" onClick={copy} disabled={!code} className="flex h-12 cursor-pointer items-center justify-center gap-2 rounded-lg border border-gs-border-strong font-semibold disabled:cursor-not-allowed disabled:opacity-50">
            {copied === 'yes' ? <><Check aria-hidden className="size-4" />Code copied</> : <><Copy aria-hidden className="size-4" />{copied === 'failed' ? 'Copy it by hand' : 'Copy code'}</>}
          </button>
        </div>
        <p className="mt-6 text-[13px] text-gs-text-2">Don't have the app? <a className="underline underline-offset-4" href={link("/#download")}>Get Enablit</a>. Questions: {CONTACT.email}.</p>
      </div>
    </div>
  );
}

export function NotFoundPage() {
  return (
    <div className="en-frame grid min-h-[70dvh] place-items-center pt-[calc(var(--en-nav)+40px)] text-center">
      <div>
        <p className="font-mono text-[13px] text-gs-text-2">404</p>
        <h1 className="mt-3 text-[40px] leading-none font-bold tracking-[-0.04em]">This page is resting.</h1>
        <p className="mt-3 text-gs-text-2">It doesn't exist, or it moved.</p>
        <a href={link("/")} className="mt-8 inline-flex h-12 items-center rounded-lg bg-gs-text px-6 font-semibold text-gs-bg">Back to Enablit</a>
      </div>
    </div>
  );
}
