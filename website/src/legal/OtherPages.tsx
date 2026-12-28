import { useEffect, useState } from 'react';
import { link } from '../lib/paths';
import { PageSky } from '../pages/PageSky';
import { LegalLayout, Mail } from './LegalLayout';

export function DeletionPage() {
  return (
    <LegalLayout
      weather="needs" hint="Move over the snow to melt it"
      title="Deleting your data"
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
              <li>On a phone: More, then Privacy, then <strong>Delete this phone's record</strong>. Do this before you uninstall Enablit.</li>
              <li>On a computer: More, then Advanced, then <strong>What Enablit shares</strong>, then <strong>Delete and stop</strong>.</li>
              <li>The push token is removed at the phone's next check-in after you turn notifications off.</li>
              <li>If you asked for your link on the website: answer our message with "delete", or email <Mail /> from the same address or with the same number. Otherwise it goes by itself 90 days after we sent your link.</li>
              <li>If you can't use the app any more, email <Mail /> with your device's code. The code is part of links you share, so we can ask for more proof that the device is yours. We answer within 30 days.</li>
            </ul>
            <p>What stays for a while after that, such as backups, is in section 10 of the <a href={link('/privacy/')}>Privacy Policy</a>.</p>
          </>
        ) },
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

  return (<>
    <PageSky weather="on" short title="You’re invited" lede="This link opens somebody’s drive in the Enablit app. If the app didn’t open by itself, press the button.">
      <p className="mt-7 flex flex-wrap gap-3"><a href={appLink} className="en-btn en-btn-sun">Open in the app</a>
        <button type="button" onClick={() => void copy()} disabled={!code} className="en-btn">{copied === 'yes' ? 'Code copied' : copied === 'failed' ? 'Copy it by hand below' : 'Copy the code'}</button></p>
    </PageSky>
    <section className="en-frame en-section"><div className="en-container max-w-3xl">
      <h2 className="en-h3">The code</h2><p className="mt-2 text-[17px] text-gs-text-2">You can also paste it in the app: More, then Connect another phone.</p>
      <p className="en-card mt-4 p-4 font-mono text-[15px] [overflow-wrap:anywhere]">{code || 'This link has no code in it. Ask for a new one.'}</p>
      <p className="mt-8 text-[17px]">Don’t have the app? <a className="underline underline-offset-4" href={link('/download/')}>Get Enablit</a>. Not working? <a className="underline underline-offset-4" href={link('/support/')}>We’ll help</a>.</p>
    </div></section>
  </>);
}

export function NotFoundPage() {
  return (
    <PageSky weather="off" title="Nobody’s awake here" lede="This page doesn’t exist, or it moved." hint="Tap the sky for a shooting star">
      <p className="mt-7"><a href={link('/')} className="en-btn en-btn-sun">Back to the start</a></p>
    </PageSky>
  );
}
