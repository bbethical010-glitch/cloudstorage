import { CONTACT, SERVICES } from '../config';
import { LegalLayout, Mail } from './LegalLayout';
import { link } from '../lib/paths';
import { SKIES } from '../sky/skies';

const UMBRELLA = { ...SKIES.busy, field: '#7552A3', soft: '#8A68B6' };

export function PrivacyPage() {
  return (
    <LegalLayout
      weather="busy" scene="umbrella" sky={UMBRELLA} hint="Your files stay dry. Move the umbrella"
      title="Privacy Policy"
      intro={<p>Enablit turns your Android phone or your computer into your own cloud. This policy explains what stays with you, the small amount of information the app sends so its online services work, and the choices you have. It covers the Enablit apps for Android, Mac and Windows, their online services and this website.</p>}
      sections={[
        { id: 'short', title: 'The short version', body: (
          <ul>
            <li><strong>Your files never come to us.</strong> They live in the folder or on the drive you choose. We don't keep a copy.</li>
            <li><strong>There's no account with us.</strong> Your name and password are set on your phone or computer and checked there.</li>
            <li><strong>Every few hours the phone checks in</strong> with Enablit's service, sending its phone code, app and Android version and whether notifications are on (and a push token while they are). Nothing else, unless you choose to share your phone model.</li>
            <li><strong>A computer checks in too, but only while its cloud is on.</strong> It sends its code, the Enablit version and the macOS or Windows version. Never the computer's name.</li>
            <li><strong>No ads, no analytics, no selling.</strong> The app has no advertising or analytics libraries, and this website sets no cookies.</li>
          </ul>
        ) },
        { id: 'phone', title: 'What stays on your phone', body: (
          <>
            <p>Everything that is yours stays on the phone running your cloud, in storage only Enablit can read:</p>
            <ul>
              <li>Your files, their names and folders, including files in the Bin and the Vault.</li>
              <li>Your name and a scrambled check of your password (a salted hash; the password itself is not stored).</li>
              <li>The people you invited, what each can do, their sign-ins and your share links.</li>
              <li>Activity, Recent and Favorites lists.</li>
              <li>The phone's identity key, created inside Android's secure key storage so it can't be copied off the phone.</li>
              <li>If the app ever crashes, a short note about the crash. It stays on the phone unless you choose to send it to us.</li>
            </ul>
            <p>Enablit can only see the folder you pick with Android's folder picker. It does not ask for access to your photos, contacts or the rest of your storage.</p>
          </>
        ) },
        { id: 'computer', title: 'What stays on your computer', body: (
          <>
            <p>With Enablit for Mac or Windows, the same things stay on the computer, in Enablit's own folder there: your name and the scrambled check of your password, the people you invited, share links, activity and a technical log. Your files stay on the drive you plugged in.</p>
            <ul>
              <li>The computer's identity key is kept in a file locked with the Mac's Keychain or with Windows' own data protection for your account.</li>
              <li>Enablit only puts the drive you choose online. It looks at which drives are plugged in so you can pick one, and sends nothing about them to us.</li>
            </ul>
          </>
        ) },
        { id: 'checkin', title: 'What the phone sends, and why', body: (
          <>
            <p>To keep your link working and tell you about updates, the phone checks in with Enablit's service (run on {SERVICES.controlHost}) every few hours. A check-in is signed by the phone's key and contains:</p>
            <table>
              <thead><tr><th>What</th><th>Why</th></tr></thead>
              <tbody>
                <tr><td>Phone code (a random 64-character address made from the phone's key, not your number)</td><td>To recognise the same phone between check-ins and to block abuse</td></tr>
                <tr><td>App version and Android version</td><td>To tell you when an update is needed and to fix problems</td></tr>
                <tr><td>Whether notifications are on</td><td>To know if a notice can reach you</td></tr>
                <tr><td>A push token, only while notifications are allowed</td><td>To send notices such as "your cloud stopped" through {SERVICES.push}</td></tr>
                <tr><td>Phone maker and model, <strong>only if you turn on "Also share my phone model"</strong></td><td>To fix problems on specific phones</td></tr>
              </tbody>
            </table>
            <p>The service replies with notices for your phone: whether an update is needed, a maintenance message, and whether remote access is paused. File names, contents, passwords and sign-in details are never sent.</p>
            <h3>What a computer sends</h3>
            <p>While its cloud is on, a computer checks in every few hours in the same signed way. It sends its code (made from the computer's key), the Enablit version, and whether it runs macOS or Windows and which version. It has no push token, and never sends the computer's name.</p>
            <p>Apart from that, Enablit on a computer asks a few times a day whether there is a newer version. That request contains nothing about you, your computer or your cloud.</p>
            <h3>How long we keep it</h3>
            <ul>
              <li>The record of a phone or computer is deleted automatically 12 months after its last check-in.</li>
              <li>The history of check-ins and online/offline changes is deleted after 90 days.</li>
              <li>The push token is removed when notifications are turned off, or with the phone's record.</li>
            </ul>
          </>
        ) },
        { id: 'relay', title: 'When you open your files over the internet', body: (
          <>
            <p>While your cloud is on, your phone or computer keeps a connection open to Enablit's relay ({SERVICES.relay}, hosted on {SERVICES.relayHost}). When you open your link in a browser, the relay passes requests and files between the browser and your phone or computer.</p>
            <ul>
              <li><strong>The relay never stores your files.</strong> It forwards them in memory and keeps only the short-lived connection details it needs to route traffic, which are cleared when it restarts.</li>
              <li><strong>Traffic is encrypted in transit</strong> (HTTPS/TLS) between your browser, the relay and your phone or computer. The relay decrypts traffic only to pass it along; it does not inspect or keep file contents.</li>
              <li><strong>Vault files are encrypted in your browser</strong> before they leave it, so the relay only ever sees them encrypted.</li>
              <li>Where possible, a browser and a phone can connect more directly. A connection helper ({SERVICES.turnHost}) may carry that encrypted traffic when a direct path is blocked.</li>
              <li>Like any web server, the relay and these providers see IP addresses while connections are open, and their hosting providers may keep standard request logs under their own policies.</li>
            </ul>
          </>
        ) },
        { id: 'push', title: 'Notifications', body: (
          <p>On phones, push notices are delivered by {SERVICES.push}, a Google service. While notifications are allowed, the app registers a push token with Google and shares it with Enablit's service so we can send notices to that phone. Google processes this under its own privacy policy. Turn notifications off in Android settings to stop push notices; the app then stops sending the token.</p>
        ) },
        { id: 'website', title: 'This website', body: (
          <>
            <p>This website sets no cookies and uses no analytics or tracking. Fonts and images are served from the site itself.</p>
            <p>If you switch between light and dark, the choice is saved in your browser's local storage and never sent anywhere. The site and the downloads for Mac and Windows are hosted on {SERVICES.siteHost}. Cloudflare may log visitors' IP addresses to run and protect its service. We don't count or follow who downloads.</p>
          </>
        ) },
        { id: 'problems', title: 'Problem reports you send', body: (
          <>
            <p>When something goes wrong, the app offers "Report this problem". <strong>Nothing is sent unless you tap Send.</strong> You can see the whole report first. It contains what went wrong and where, the time, the app version, the Android, macOS or Windows version, your note if you write one, and the app's recent technical log. After a crash it also has the log from before it. On a phone, a tick box says whether the maker and model go along.</p>
            <p>File names, people's names, passwords and links are taken out before it is sent. A report isn't linked to your phone or computer, so deleting its record doesn't delete a report. We delete reports after 90 days. To limit abuse we also keep a scrambled (hashed) form of the sender's IP address.</p>
          </>
        ) },
        { id: 'reports', title: 'What you write to us on this website', body: (<>
          <p>The form on the Report page only sends something when you press the button. For a problem, a complaint or an idea we get your text, and your email address if you add it. When the form opens your own email app instead, you send it like any other email, and we see the address it comes from.</p>
          <p>If someone reports a share link for abuse, we keep the reported link, the reason, any details and contact address they choose to give, and a scrambled (hashed) form of their IP address, so we can act on the report and prevent spam. Reports about a shared link are deleted up to 12 months after they are resolved, and other messages sent with the form after 90 days.</p>
        </>) },
        { id: 'never', title: 'What we never do', body: (
          <ul>
            <li>We don't sell or rent information about you.</li>
            <li>We don't show ads or use advertising IDs.</li>
            <li>We don't use analytics or tracking SDKs in the app or on this site.</li>
            <li>We don't read, scan or train anything on your files. We don't have them.</li>
          </ul>
        ) },
        { id: 'choices', title: 'Your choices and rights', body: (
          <>
            <ul>
              <li><strong>Phone model:</strong> off unless you turn on "Also share my phone model" in the app.</li>
              <li><strong>Push token:</strong> turn notifications off and it is no longer sent or kept.</li>
              <li><strong>A phone's record:</strong> in the app, open More, then Privacy, and choose <strong>Delete this phone's record</strong>.</li>
              <li><strong>A computer's record:</strong> in Enablit on the computer, open More, then Advanced, then <strong>What Enablit shares</strong>, and choose <strong>Delete and stop</strong>. The computer then doesn't check in any more; your cloud goes on working.</li>
              <li><strong>Everything online:</strong> stop using the app and the record deletes itself after 12 months, or email <Mail /> with your phone's or computer's code (shown in the app) and we'll delete it sooner.</li>
              <li><strong>Everything on the phone or computer:</strong> see <a href={link("/deletion/")}>Data deletion</a>.</li>
            </ul>
            <p>Depending on where you live, you may have rights to access, correct, delete or object to the processing of information about you. Write to <Mail /> and we'll respond within 30 days. Because we have no account or name for you, we may ask for that code to find the right record.</p>
          </>
        ) },
        { id: 'security', title: 'How information is protected', body: (
          <p>Check-ins are signed with a key that never leaves the phone or computer, and the service rejects replays. Passwords are stored only as salted hashes on your own device. The online services run on {SERVICES.controlHost}, {SERVICES.relayHost} and {SERVICES.turnHost}, and access to their data is limited to the people who run Enablit and protected with passkeys. No system is perfectly secure, so please keep your phone and computer locked and your password private.</p>
        ) },
        { id: 'children', title: 'Children', body: <p>Enablit is not directed to children under 13, and we don't knowingly collect information from them.</p> },
        { id: 'transfers', title: 'Where information is processed', body: <p>Our service providers may process the small amount of information above in countries other than yours, including the United States and the European Union, under their own safeguards.</p> },
        { id: 'changes', title: 'Changes to this policy', body: <p>We'll update the date at the top when this policy changes. If a change affects what the app sends, we'll say so in the app before it takes effect.</p> },
        { id: 'contact', title: 'Contact', body: <p>Enablit is published by {CONTACT.publisher}. Questions or requests: <Mail />.</p> },
      ]}
    />
  );
}
