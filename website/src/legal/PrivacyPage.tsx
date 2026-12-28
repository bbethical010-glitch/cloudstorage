import { CONTACT } from '../config';
import { LegalLayout, Mail } from './LegalLayout';
import { SKIES } from '../sky/skies';

const UMBRELLA = { ...SKIES.busy, field: '#7552A3', soft: '#8A68B6' };

export function PrivacyPage() {
  return (
    <LegalLayout
      weather="busy" scene="umbrella" sky={UMBRELLA} hint="Your files stay dry. Move the umbrella"
      title="Privacy Policy"
      intro={<p>Enablit puts a drive or folder you own online from your own Android phone, Mac or Windows computer. This policy covers the apps, the web console, the online services behind them and the website.</p>}
      sections={[
        { id: 'short', title: 'The short version', body: (
          <>
            <ul>
              <li><strong>We don't store your files.</strong> They stay on the drive or folder you choose. When someone opens them over the internet, they can pass through our relay on the way.</li>
              <li><strong>There is no Enablit account.</strong> Your name and password are set and checked on your own device.</li>
              <li><strong>Your device checks in with us.</strong> It sends a device code, version numbers and how much data it moved. While your cloud is on, it also tells our relay how full your storage is.</li>
              <li><strong>You can delete the check-in record</strong> in the app.</li>
              <li><strong>If you ask for your link on our website,</strong> we use your email or WhatsApp number only to send it and help you get started, then delete it.</li>
              <li><strong>No ads, no analytics tools, no selling of data.</strong></li>
            </ul>
          </>
        ) },
        { id: 'who', title: '1. Who we are', body: (
          <>
            <table>
              <tbody>
                <tr><td>Publisher (legal name)</td><td>{CONTACT.publisher}</td></tr>
                <tr><td>Postal address</td><td>{CONTACT.address}</td></tr>
                <tr><td>Privacy contact (email)</td><td><Mail /></td></tr>
                <tr><td>Grievance officer for India</td><td>{CONTACT.publisher}, at the address and email above</td></tr>
              </tbody>
            </table>
            <p>"We" means this publisher. We decide how the information in sections 3 to 8 is used. The owner of each cloud decides what is stored there, who is invited and what is shared.</p>
          </>
        ) },
        { id: 'device', title: '2. What stays on your device', body: (
          <>
            <ul>
              <li><strong>Your files and their names.</strong> Deleted files wait in the Bin on the same drive for 30 days. Enablit then erases them the next time it runs its clean-up.</li>
              <li><strong>Your sign-in.</strong> Your name, and a salted hash of your password. We never store the password itself.</li>
              <li><strong>The people you invite,</strong> their roles, their sign-ins (which end after 24 hours), and your share links.</li>
              <li><strong>History.</strong> A list of who opened, added, changed or deleted which file, and sign-ins. The latest 1,000 entries are shown.</li>
              <li><strong>Recent transfers,</strong> with file names. Also the other Enablit devices you connected to, with your sign-in to them encrypted.</li>
              <li><strong>The name you give this device,</strong> if any. People who sign in to your cloud see it.</li>
              <li><strong>A technical log,</strong> and a note about the last crash.</li>
              <li><strong>The device's identity key.</strong> It is held in Android Keystore, or in a file locked with macOS Keychain or Windows data protection.</li>
            </ul>
            <p><strong>Permissions on Android.</strong> Enablit sees only the folder you pick. It uses the camera to scan a connection code, notifications to show that your cloud is running, and start-up and background permissions to keep your cloud on. It doesn't ask for your contacts, location, microphone or photo library. The app's data is left out of Android backups.</p>
          </>
        ) },
        { id: 'checkin', title: '3. Check-ins', body: (
          <>
            <p>After you set up your cloud, a phone checks in about every six hours when it has internet, when your cloud starts and when its push token changes. A computer does so only while its cloud is on.</p>
            <table>
              <thead><tr><th>What we receive</th><th>Why</th></tr></thead>
              <tbody>
                <tr><td>Device code (made from the device's key; it is also part of your cloud's link) and public key</td><td>To recognise the device, verify the check-in and stop misuse</td></tr>
                <tr><td>Enablit version, and Android, macOS or Windows version</td><td>To know which versions are in use and when an update is needed</td></tr>
                <tr><td>Whether notifications are on (phones)</td><td>To know if a notice can reach you</td></tr>
                <tr><td>Push token (phones, only while notifications are allowed)</td><td>To tell you that your cloud stopped, or send news about Enablit</td></tr>
                <tr><td>How much data went directly, through our connection helper and through our relay, as amounts</td><td>To see how well direct connections work</td></tr>
                <tr><td>Phone maker and model, <strong>only if you turn it on</strong></td><td>To fix problems on specific phones</td></tr>
                <tr><td>When your cloud goes online or offline (from our relay)</td><td>To show whether it is running and send the offline notice</td></tr>
              </tbody>
            </table>
            <p>Check-ins never contain file names, file contents, your name or your password. The apps also ask us which versions are supported. That request contains nothing that identifies you, apart from the IP address every internet request carries.</p>
          </>
        ) },
        { id: 'relay', title: '4. When your cloud is online', body: (
          <>
            <p><strong>The relay.</strong> While your cloud is on, your device stays connected to our relay. It regularly reports (a phone about every 15 seconds) how much storage is used, how much there is in total, and whether public access is on. The relay keeps only the latest values with your device code and the time.</p>
            <p><strong>What passes through it.</strong> Web pages, file lists, sign-ins, uploads, share links and some downloads pass through the relay. Connections to and from it are encrypted, but the relay has to decrypt this traffic in its memory to pass it on. That includes the name and password typed when someone signs in through a browser. Our relay software doesn't store files or passwords, and doesn't write file names to its own logs. Requested addresses can include file names and share-link codes, and our hosting provider can log those addresses.</p>
            <p><strong>Direct connections.</strong> When someone who is signed in opens your cloud in a browser or in Enablit for Mac or Windows, their device first tries to connect straight to yours, encrypted between the two. This means:</p>
            <ul>
              <li>the two devices learn each other's IP addresses;</li>
              <li>they ask Google and Cloudflare servers (STUN) for their public address, so those companies see the IP address;</li>
              <li>if no direct path works, our connection helper passes the data on. It can't read it, but it sees IP addresses and your device code, and writes connection logs.</li>
            </ul>
            <p><strong>IP addresses of visitors.</strong> The relay passes a visitor's IP address to the device they are visiting. The device uses it in memory, for about a minute, to limit password guessing.</p>
            <p>If you set your own online address in the app, that server's operator handles this traffic instead.</p>
          </>
        ) },
        { id: 'push', title: '5. Push notifications', body: (
          <>
            <p>Push uses Google Firebase Cloud Messaging. On phones with Google Play services, Firebase gives the app an installation ID and a push token. Google can create these even if notifications are off, but we receive the token only while they are allowed. Android 13 and later ask you first. On older versions notifications are normally on until you turn them off. After you turn them off, we delete our copy at the phone's next check-in. We don't delete the ID and token held by Google. The app also uses Google Play to look for updates.</p>
          </>
        ) },
        { id: 'reports', title: '6. Problem reports and messages', body: (
          <>
            <p><strong>From the apps.</strong> A report is sent only when you choose to send it. You can read it all first, except in the small window a computer shows if Enablit itself breaks down. It contains what went wrong, the screen, the time, version numbers, your note, the recent technical log, the type and state of the connection (such as Wi-Fi, mobile or VPN), recent crash information, and, if the switch is on, your phone's maker and model or your computer's system and processor type. On computers that switch starts on, and that small window always includes it.</p>
            <p>The app removes links, file paths, device codes and passwords it recognises. <strong>It can't recognise a name or anything else you type in the note.</strong> A report doesn't contain your device code. Each has a reference number. If it can't be delivered, it waits on your device for up to 7 days and is sent when there is internet.</p>
            <p><strong>Reports about a shared link.</strong> We receive the link, the reason, and any details and contact address you add.</p>
            <p><strong>Limiting misuse.</strong> For reports, sign-ups, and requests to delete a record, we turn the sender's IP address into a shortened hash so we can count requests. For reports about a shared link we also keep that hash with the report.</p>
            <p><strong>Email.</strong> If you email us, we receive your address and message.</p>
            <h3 id="sign-up">Asking for your link on the website</h3>
            <p>On the sign-up page you tell us what your drive plugs into and give us <strong>either your email address or your WhatsApp number</strong>. We use it to send you your link and to help you get started, and for nothing else. You agree to this when you press the button, and you can change your mind at any time: write to the privacy contact in section 1, or answer our message with "delete".</p>
            <ul>
              <li><strong>Email:</strong> it is sent automatically from our Gmail address.</li>
              <li><strong>WhatsApp:</strong> a person writes to you from our WhatsApp account.</li>
              <li><strong>Instagram:</strong> the button only opens a chat. We get what you write there and your Instagram name, but don't add them to our list.</li>
              <li><strong>First versions on Android:</strong> your link can lead to a Google Group and a Google Play page. What you do there is between you and Google, and we can see the address you join the group with.</li>
              <li><strong>Robot check:</strong> once you start to fill in the form, Cloudflare Turnstile looks at your browser and connection to tell people from robots. Cloudflare receives your IP address for this.</li>
            </ul>
          </>
        ) },
        { id: 'browser', title: '7. Browser storage', body: (
          <>
            <p>We set no cookies in the web console or on the website. The browser itself keeps:</p>
            <ul>
              <li><strong>console, until the tab closes:</strong> your sign-in and name;</li>
              <li><strong>console, until finished or cleared:</strong> unfinished uploads and changes waiting to be sent, which can include files;</li>
              <li><strong>console and website, until cleared:</strong> choices such as light or dark.</li>
            </ul>
            <p>These are for features you use, not for tracking. The robot check on the sign-up page runs in a small frame that belongs to Cloudflare, which may keep information there to do its check.</p>
          </>
        ) },
        { id: 'providers', title: '8. Who receives information', body: (
          <>
            <table>
              <thead><tr><th>Provider</th><th>What for</th><th>Where</th></tr></thead>
              <tbody>
                <tr><td>Cloudflare</td><td>Check-in service, reports, sign-ups and robot check, database, website, downloads, STUN</td><td>US company with data centres in many countries</td></tr>
                <tr><td>Render</td><td>Relay</td><td>US company; our relay runs in Singapore</td></tr>
                <tr><td>Microsoft Azure</td><td>Connection helper</td><td>Azure's East Asia region</td></tr>
                <tr><td>Google</td><td>Push notifications, Play updates, STUN, sending the sign-up emails (Gmail)</td><td>US company with data centres in many countries</td></tr>
                <tr><td>Meta</td><td>WhatsApp and Instagram, if you choose to get your link there</td><td>US company with data centres in many countries</td></tr>
              </tbody>
            </table>
            <p>These providers see the IP address of whoever connects to them, and can keep their own request logs. For our Cloudflare services, request logging is switched on.</p>
            <p>So information is handled outside India, the EU, the UK and other places where you may live. We don't sell information or share it for advertising. We would give information to an authority only where a law that applies to us requires it. We could give only what this policy lists.</p>
            <p>People you invite, or give a link to, can see what you let them see.</p>
          </>
        ) },
        { id: 'keep', title: '9. How long we keep it', body: (
          <>
            <table>
              <thead><tr><th>Information</th><th>Kept</th></tr></thead>
              <tbody>
                <tr><td>Device record, including push token</td><td>Until you delete it, or 12 months after the last check-in</td></tr>
                <tr><td>Check-in and online/offline history, daily data amounts, record of notices sent</td><td>90 days</td></tr>
                <tr><td>Announcements we send; one sent to chosen phones lists their device codes</td><td>12 months</td></tr>
                <tr><td>Relay's note of storage size and last time online</td><td>7 days after the last contact, or until the relay restarts, if sooner</td></tr>
                <tr><td>Problem reports</td><td>90 days, or less if there are more than 2,000</td></tr>
                <tr><td>Reports about a shared link</td><td>Until resolved, then 12 months</td></tr>
                <tr><td>Email address or WhatsApp number from the sign-up page</td><td>90 days after we sent your link, or 12 months if we never could; sooner if you ask</td></tr>
                <tr><td>Our messages with you in Gmail, WhatsApp or Instagram</td><td>Until we no longer need them to help you, or until you ask</td></tr>
                <tr><td>IP hashes used for counting requests</td><td>About a day</td></tr>
                <tr><td>Blocks on a device or link, with the reason</td><td>No fixed end; kept to prevent repeated misuse</td></tr>
                <tr><td>Our log of staff actions, which can name a device or link by the start of its code</td><td>12 months</td></tr>
              </tbody>
            </table>
            <p>Clean-up runs on a schedule, so deletion can come slightly later. Deleted information also stays in database backups until they are replaced: Cloudflare's recovery history, and up to 12 copies we make ourselves. Logs of our connection helper and our providers follow their own settings.</p>
          </>
        ) },
        { id: 'choices', title: '10. Your choices', body: (
          <>
            <ul>
              <li><strong>Delete the record of a phone:</strong> More → Privacy → <strong>Delete this phone's record</strong>.</li>
              <li><strong>Delete the record of a computer:</strong> More → Advanced → What Enablit shares → <strong>Delete and stop</strong>.</li>
            </ul>
            <p>Either one stops check-ins, and your cloud keeps working. It doesn't remove an active block, reports, staff log entries, a list of phones chosen for an announcement, backups, the relay's note, or the ID and token held by Google.</p>
            <ul>
              <li><strong>Sign-up on the website:</strong> answer our message with "delete", or write to the privacy contact.</li>
              <li><strong>Phone model:</strong> off unless you turn on "Also share my phone model".</li>
              <li><strong>Push:</strong> turn notifications off in Android settings.</li>
              <li><strong>Remove everything from a phone:</strong> delete the record first, then uninstall. Your files, including the Bin, stay on the drive.</li>
              <li><strong>Remove your data from a computer:</strong> More → Advanced → <strong>Remove Enablit's data</strong>. It also asks us to delete the online record. A problem report still waiting to be sent isn't removed.</li>
            </ul>
          </>
        ) },
        { id: 'rights', title: '11. Your rights', body: (
          <>
            <p>Depending on where you live, you can ask us to show, correct, delete, limit the use of, or give you a copy of information about you, or object to its use. You can withdraw consent at any time by using the choices above; this doesn't affect what happened before. Write to the privacy contact in section 1. We answer within 30 days.</p>
            <p>We have no accounts, so we need something to find your information: a device code, a report's reference number, or the email address or number you signed up with. Your device code is part of links you share, so knowing it doesn't prove that the device is yours. We can ask for more proof. Deleting in the app is quicker because the device proves itself.</p>
            <p>If a cloud's owner invited you, ask that owner about files, sign-ins and history on their device. We can't see or change them.</p>
            <p>We make no decisions about you by automated means that have legal or similarly significant effects.</p>
            <h3>India</h3>
            <p>We handle the items in sections 3 to 6 for the purposes given there. You can ask for a summary of your data and who received it, ask for correction or erasure, withdraw consent as easily as you gave it, name someone to act for you if you die or can't act, and raise a grievance with the grievance officer in section 1. If our answer doesn't settle it, you can complain to the Data Protection Board of India.</p>
            <h3>EU, EEA and UK</h3>
            <table>
              <thead><tr><th>What we do</th><th>Legal basis</th></tr></thead>
              <tbody>
                <tr><td>Run the relay, connections and share links</td><td>Needed to provide the service you ask for</td></tr>
                <tr><td>Check-ins, data amounts, version checks</td><td>Our legitimate interest in keeping the service working and up to date</td></tr>
                <tr><td>Limiting requests, blocks, reports about links, staff log</td><td>Our legitimate interest in safety and preventing misuse</td></tr>
                <tr><td>Problem reports and messages</td><td>Our legitimate interest in fixing problems you tell us about</td></tr>
                <tr><td>Sign-ups for your link</td><td>Your consent</td></tr>
                <tr><td>Phone model</td><td>Your consent</td></tr>
                <tr><td>Push notices</td><td>Your consent where Android asks you (13 and later); otherwise our legitimate interest in telling you that your cloud stopped</td></tr>
              </tbody>
            </table>
            <p>You don't have to give us any of this by law. Without the relay connection, your cloud can't be reached from outside. You can delete the check-in record and still use Enablit. You can complain to the data protection authority where you live or work.</p>
            <h3>California</h3>
            <p>These are the categories we have collected in the last 12 months, from you, your device, people who report links and people who sign up:</p>
            <table>
              <thead><tr><th>Category</th><th>Examples</th><th>Given to</th></tr></thead>
              <tbody>
                <tr><td>Identifiers</td><td>Device code, push token, IP address, an email address or phone number you give us</td><td>The providers in section 8</td></tr>
                <tr><td>Internet or network activity</td><td>Check-in and online times, data amounts, storage size, technical logs</td><td>The providers in section 8</td></tr>
              </tbody>
            </table>
            <p>The purposes are in sections 3 to 6 and the retention times in section 9. We haven't sold this information or shared it for cross-context behavioural advertising, including for anyone under 16. Sign-in details pass through the relay only to sign you in; we don't use them for anything else.</p>
            <p>You can ask to know, get, correct or delete your information, in the app or by email. Someone you authorise can ask for you; we'll check that they may. We won't treat you worse for asking.</p>
          </>
        ) },
        { id: 'security', title: '12. Security', body: (
          <>
            <p>Connections to our services use HTTPS. Check-ins are signed with a key that stays on the device, and repeated copies are refused. Passwords are stored on your device as salted PBKDF2 hashes. Sign-in attempts are limited. Access to our dashboard needs a passkey. Files on your drive are <strong>not</strong> encrypted by Enablit, so anyone who has the drive can read them. No system is perfectly secure.</p>
          </>
        ) },
        { id: 'children', title: '13. Children', body: (
          <>
            <p>People under 18 can use Enablit with the permission of a parent or guardian. We don't ask anyone's age or check that permission. The sign-up page asks under-18s to check with a parent or guardian first. We don't show ads to anyone or build profiles for advertising. A parent or guardian can delete the device's record as described in section 10, or write to the privacy contact and we'll delete what we can find.</p>
          </>
        ) },
        { id: 'changes', title: '14. Changes', body: (
          <>
            <p>We'll change the date on this page when the policy changes. We'll also announce important changes in the app, on devices that still check in.</p>
          </>
        ) },
      ]}
    />
  );
}
